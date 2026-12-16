@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.player.betterlyrics

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricWord
import com.codetrio.spatialflow.ui.components.LiquidGlassActionPill
import com.codetrio.spatialflow.ui.player.video.VideoOpticalPill
import com.codetrio.spatialflow.ui.theme.observeKey
import com.shashwat.liquidass.Backdrop
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.isActive

/**
 * BetterLyrics Karaoke Stage Overlay (`[data-layout="stage"]` and `.blyrics-karaoke-surface`).
 *
 * Floating translucent plate that hovers over full video with live spring physics:
 * - Damping ratio: 0.68f, stiffness: 300f
 * - Adapts across Liquid Glass, Frosted Haze, and Solid State based on Appearance settings.
 * - Displays active singing line with live word-by-word syllable fill and glow.
 * - Shows upcoming line with 0.40 opacity for karaoke preview.
 */
@OptIn(ExperimentalAnimationApi::class, ExperimentalLayoutApi::class)
@Composable
fun BetterLyricsKaraokeStage(
    lyrics: List<LyricLine>,
    currentPositionProvider: () -> Int,
    isPlaying: Boolean,
    onCloseStage: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    tokens: BetterLyricsStyleTokens = remember { BetterLyricsStyleTokens() }
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val allInOneLiquidGlass by prefs.observeKey("all_in_one_liquid_glass", false)
    val navigationBlur by prefs.observeKey("navigation_blur", true)

    // Sub-frame clock for smooth syllable swipe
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
                    interpolatedPosMs = if (kotlin.math.abs(diff) > 250f) actual else predicted + diff * 0.15f
                }
            }
        }
    }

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

    val activeLine = if (activeIndex in lyrics.indices) lyrics[activeIndex] else null
    val nextLine = if (activeIndex + 1 in lyrics.indices) lyrics[activeIndex + 1] else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Floating Karaoke Surface Plate with Spring Physics
        VideoOpticalPill(
            allInOneLiquidGlass = allInOneLiquidGlass,
            navigationBlur = navigationBlur,
            backdrop = backdrop,
            hazeState = hazeState,
            shape = RoundedCornerShape(tokens.karaokePlateCornerRadius),
            contentPadding = 12.dp,
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 300f
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top micro-bar: stage indicator & dismiss button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = "KARAOKE STAGE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            ),
                            color = Color.White.copy(alpha = 0.70f)
                        )
                    }

                    IconButton(
                        onClick = onCloseStage,
                        modifier = Modifier.size(28.dp),
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FullscreenExit,
                            contentDescription = "Exit Stage",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Active singing line
                AnimatedContent(
                    targetState = activeLine,
                    transitionSpec = {
                        (fadeIn(animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f)) +
                                slideInVertically(animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f)) { it / 2 })
                            .togetherWith(
                                fadeOut(animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f)) +
                                        slideOutVertically(animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f)) { -it / 2 }
                            )
                    },
                    label = "stageActiveLine"
                ) { line ->
                    if (line != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (line.isWordByWord && line.words.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    line.words.forEach { word ->
                                        StageWordItem(
                                            word = word,
                                            currentPosMs = interpolatedPosMs.toLong()
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = line.content,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 24.sp,
                                        lineHeight = 30.sp,
                                        shadow = Shadow(
                                            color = Color.White.copy(alpha = 0.65f),
                                            offset = Offset.Zero,
                                            blurRadius = 16f
                                        )
                                    ),
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                            }

                            val romanized = line.romanizedContent
                            if (!romanized.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = romanized,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp
                                    ),
                                    color = Color.White.copy(alpha = 0.65f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "♪ ♫ ♪",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.50f)
                        )
                    }
                }

                // Upcoming line preview (dimmed 0.40)
                if (nextLine != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = nextLine.content,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            lineHeight = 20.sp
                        ),
                        color = Color.White.copy(alpha = 0.40f),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Word with live syllable fill on the Stage plate.
 */
@Composable
private fun StageWordItem(
    word: LyricWord,
    currentPosMs: Long
) {
    val wordStart = word.absoluteStartTimeMs
    val wordEnd = wordStart + word.durationMs

    val progress = when {
        currentPosMs >= wordEnd -> 1.0f
        currentPosMs <= wordStart -> 0.0f
        else -> ((currentPosMs - wordStart).toFloat() / word.durationMs.toFloat()).coerceIn(0f, 1f)
    }

    Box(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
        Text(
            text = word.text,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                lineHeight = 30.sp
            ),
            color = Color.White.copy(alpha = 0.35f)
        )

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
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        shadow = Shadow(
                            color = Color.White.copy(alpha = 0.75f),
                            offset = Offset.Zero,
                            blurRadius = 16f
                        )
                    ),
                    color = Color.White
                )
            }
        }
    }
}

