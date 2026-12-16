package com.codetrio.spatialflow.ui.player.betterlyrics

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricWord
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * BetterLyrics Scrolling Lyrics Engine.
 *
 * Implements:
 * - 12% top and 16% bottom alpha gradient masks (.blyrics-pip-content).
 * - Focus target scroll anchoring at 37% height (--blyrics-target-scroll-pos-ratio: 0.37).
 * - Active line scaled to 1.08x with high-contrast glow (--blyrics-active-scale: 1.08).
 * - Word-by-word syllable fill sweep when syllable timestamps exist.
 * - Inactive lines dimmed to 0.35 opacity (--blyrics-dimmed-opacity: 0.35).
 * - Romanized lyrics underneath at 0.60 opacity.
 * - Tap-to-seek with haptic feedback.
 */
@Composable
fun BetterLyricsScroller(
    lyrics: List<LyricLine>,
    currentPositionProvider: () -> Int,
    isPlaying: Boolean,
    onSeekTo: (Int) -> Unit,
    contentColor: Color,
    dynamicAccentColor: Color,
    modifier: Modifier = Modifier,
    tokens: BetterLyricsStyleTokens = remember { BetterLyricsStyleTokens() },
    onLineLongClick: ((LyricLine) -> Unit)? = null
) {
    val listState = rememberLazyListState()
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()

    // ── High-frequency sub-frame playback clock ──
    var interpolatedPosMs by remember { mutableFloatStateOf(currentPositionProvider().toFloat()) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            interpolatedPosMs = currentPositionProvider().toFloat()
            return@LaunchedEffect
        }
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameTimeNanos ->
                val actual = currentPositionProvider().toFloat()
                if (lastFrameNanos == 0L) {
                    interpolatedPosMs = actual
                    lastFrameNanos = frameTimeNanos
                } else {
                    val dt = (frameTimeNanos - lastFrameNanos) / 1_000_000f
                    lastFrameNanos = frameTimeNanos
                    val predicted = interpolatedPosMs + dt
                    val diff = actual - predicted
                    interpolatedPosMs = if (kotlin.math.abs(diff) > 250f) {
                        actual
                    } else {
                        predicted + diff * 0.15f
                    }
                }
            }
        }
    }

    // ── Active line index computation ──
    val activeIndex by remember(lyrics) {
        derivedStateOf {
            val pos = interpolatedPosMs.toLong()
            if (lyrics.isEmpty() || pos < lyrics.first().startTimeMs) return@derivedStateOf -1
            var low = 0
            var high = lyrics.lastIndex
            var best = 0
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lyrics[mid].startTimeMs <= pos) {
                    best = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            best
        }
    }

    // ── User manual scroll detection ──
    var isUserInteracting by remember { mutableStateOf(false) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            isUserInteracting = true
        } else if (isUserInteracting) {
            delay(3000L)
            isUserInteracting = false
        }
    }

    // ── Auto-scroll to active line at 37% target ratio ──
    LaunchedEffect(activeIndex, isUserInteracting) {
        if (!isUserInteracting && activeIndex >= 0 && activeIndex < lyrics.size) {
            val layoutInfo = listState.layoutInfo
            val containerHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
            val targetOffset = -(containerHeight * 0.37f).toInt()
            listState.animateScrollToItem(
                index = activeIndex,
                scrollOffset = targetOffset
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val h = size.height
                if (h > 0f) {
                    val topRatio = tokens.topFadePercent.coerceIn(0f, 0.4f)
                    val bottomRatio = (1f - tokens.bottomFadePercent).coerceIn(topRatio, 1f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            topRatio to Color.Black,
                            bottomRatio to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
    ) {
        val currentPosMsProvider: () -> Long = { interpolatedPosMs.toLong() }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = 48.dp,
                bottom = 72.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(
                items = lyrics,
                key = { idx, line -> "${line.startTimeMs}_$idx" },
                contentType = { _, _ -> "lyric_line" }
            ) { index, line ->
                val isActiveLine = index == activeIndex
                val isPastLine = index < activeIndex

                BetterLyricsLineItem(
                    line = line,
                    isActive = isActiveLine,
                    isPast = isPastLine,
                    currentPosMsProvider = currentPosMsProvider,
                    contentColor = contentColor,
                    dynamicAccentColor = dynamicAccentColor,
                    tokens = tokens,
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onSeekTo(line.startTimeMs.toInt())
                    },
                    onLongClick = {
                        onLineLongClick?.invoke(line)
                    }
                )
            }
        }
    }
}

/**
 * Single line item matching BetterLyrics styles:
 * - Active: 1.08x scale, glow shadow, live word-by-word syllable sweep
 * - Inactive: 0.35 opacity, 1.0x scale
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BetterLyricsLineItem(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    currentPosMsProvider: () -> Long,
    contentColor: Color,
    dynamicAccentColor: Color,
    tokens: BetterLyricsStyleTokens,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val scaleAnim by animateFloatAsState(
        targetValue = if (isActive) tokens.activeScale else 1.0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "lineScale"
    )
    val opacityAnim by animateFloatAsState(
        targetValue = if (isActive) tokens.activeOpacity else tokens.inactiveOpacity,
        animationSpec = tween(durationMillis = 260, easing = LinearEasing),
        label = "lineOpacity"
    )

    val activeGlow = remember(contentColor) {
        Shadow(
            color = Color.White.copy(alpha = 0.55f),
            offset = Offset.Zero,
            blurRadius = 14f
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .graphicsLayer {
                scaleX = scaleAnim
                scaleY = scaleAnim
                alpha = opacityAnim
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        if (line.isWordByWord && line.words.isNotEmpty() && isActive) {
            val currentPos = currentPosMsProvider()
            // Word-by-word live syllable sweep
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalArrangement = Arrangement.Center
            ) {
                line.words.forEach { word ->
                    BetterLyricsWordItem(
                        word = word,
                        currentPosMs = currentPos,
                        contentColor = contentColor,
                        accentColor = dynamicAccentColor
                    )
                }
            }
        } else {
            // Standard whole-line text (stable FontWeight.Bold prevents variable font advance width reflow)
            Text(
                text = line.content,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    shadow = if (isActive) activeGlow else null
                ),
                color = contentColor,
                textAlign = TextAlign.Start
            )
        }

        // Romanized or translated text
        val romanized = line.romanizedContent
        if (!romanized.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = romanized,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 18.sp
                ),
                color = contentColor.copy(alpha = tokens.translatedOpacity),
                textAlign = TextAlign.Start
            )
        }
    }
}

/**
 * Renders a single word with smooth left-to-right syllable fill progress.
 */
@Composable
private fun BetterLyricsWordItem(
    word: LyricWord,
    currentPosMs: Long,
    contentColor: Color,
    accentColor: Color
) {
    val wordStart = word.absoluteStartTimeMs
    val wordEnd = wordStart + word.durationMs

    val progress = when {
        currentPosMs >= wordEnd -> 1.0f
        currentPosMs <= wordStart -> 0.0f
        else -> ((currentPosMs - wordStart).toFloat() / word.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    Box(modifier = Modifier.padding(end = 6.dp, bottom = 4.dp)) {
        // Base unfilled word (inactive opacity)
        Text(
            text = word.text,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 28.sp
            ),
            color = contentColor.copy(alpha = 0.35f)
        )

        // Filled active overlay with clipRect
        if (progress > 0f) {
            Box(
                modifier = Modifier.drawWithContent {
                    clipRect(right = size.width * progress) {
                        this@drawWithContent.drawContent()
                    }
                }
            ) {
                Text(
                    text = word.text,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        shadow = Shadow(
                            color = Color.White.copy(alpha = 0.60f),
                            offset = Offset.Zero,
                            blurRadius = 14f
                        )
                    ),
                    color = contentColor
                )
            }
        }
    }
}

