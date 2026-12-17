package com.codetrio.spatialflow.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.player.metrics.ScreenMetrics
import com.codetrio.spatialflow.ui.theme.SpatialShapes
import kotlinx.coroutines.flow.StateFlow

private enum class PlayPauseVisualState {
    PROCESSING,
    PLAYING,
    PAUSED
}

/**
 * Bottom transport controls: seek bar + M3 Expressive [ButtonGroup] with animated
 * Prev / Play-Pause / Next buttons.
 *
 * Each transport button morphs its corner radius from pill (50 dp) to rounded-rect (16 dp)
 * while pressed, driven by a spring animation on [MutableInteractionSource].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayerTransportControls(
    currentPositionProvider: () -> Int,
    duration: Int,
    isPlaying: Boolean,
    playbackFormat: String,
    contentColor: Color,
    contentSecondary: Color,
    dynamicAccentColor: Color,
    isDark: Boolean,
    metrics: ScreenMetrics,
    onSeekTo: (Int) -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
    isProcessing: Boolean = false,
    currentPositionFlow: StateFlow<Int>? = null,
    allowRealtimeUpdates: Boolean = true,
    controlContainerColor: Color? = null,
    controlBorderColor: Color? = null,
    playButtonContentColorOverride: Color? = null,
    seekbarActiveTrackColor: Color? = null,
    seekbarInactiveTrackColor: Color? = null,
    seekbarThumbColor: Color? = null,
    formatPillContainerColor: Color? = null,
    formatPillContentColor: Color? = null
) {
    val resolvedControlContainer = controlContainerColor ?: contentColor.copy(alpha = if (isDark) 0.14f else 0.10f)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Spacer(modifier = Modifier.height(if (metrics.isLandscape) 4.dp else metrics.chipGap))

        // ── Wavy seek bar ───────────────────────────────────────────────────────────
        WavySliderWithLabels(
            currentPositionProvider = currentPositionProvider,
            duration = duration,
            isPlaying = isPlaying,
            onSeekTo = onSeekTo,
            dynamicAccentColor = dynamicAccentColor,
            contentColor = contentColor,
            contentSecondary = contentSecondary,
            isDark = isDark,
            playbackFormat = playbackFormat,
            currentPositionFlow = currentPositionFlow,
            allowRealtimeUpdates = allowRealtimeUpdates,
            activeTrackColorOverride = seekbarActiveTrackColor,
            inactiveTrackColorOverride = seekbarInactiveTrackColor,
            thumbColorOverride = seekbarThumbColor,
            formatPillContainerColor = formatPillContainerColor,
            formatPillContentColor = formatPillContentColor
        )

    Spacer(modifier = Modifier.height(if (metrics.isLandscape) 6.dp else metrics.seekbarGap))

    val haptic = LocalHapticFeedback.current

    // ── Play-transport Row with crash-safe spring neighbor weights ──────────────
    val prevInteraction = remember { MutableInteractionSource() }
    val playInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    val isPrevPressed by prevInteraction.collectIsPressedAsState()
    val isPlayPressed by playInteraction.collectIsPressedAsState()
    val isNextPressed by nextInteraction.collectIsPressedAsState()
    val weightSpec = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
    val prevWeight by androidx.compose.animation.core.animateFloatAsState(
        targetValue = when {
            isPrevPressed -> 1.24f
            isPlayPressed -> 0.90f
            else -> 1f
        },
        animationSpec = weightSpec,
        label = "PrevWeight"
    )
    val playWeight by androidx.compose.animation.core.animateFloatAsState(
        targetValue = when {
            isPlayPressed -> 1.35f
            isPrevPressed || isNextPressed -> 1.00f
            else -> 1.15f
        },
        animationSpec = weightSpec,
        label = "PlayWeight"
    )
    val nextWeight by androidx.compose.animation.core.animateFloatAsState(
        targetValue = when {
            isNextPressed -> 1.24f
            isPlayPressed -> 0.90f
            else -> 1f
        },
        animationSpec = weightSpec,
        label = "NextWeight"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = metrics.marginHorizontal),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Previous
        val prevDensity = LocalDensity.current
        val prevNormalPx = remember(prevDensity) { with(prevDensity) { 50.dp.toPx() } }
        val prevPressedPx = remember(prevDensity) { with(prevDensity) { 16.dp.toPx() } }
        val prevCornerPx by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (isPrevPressed) prevPressedPx else prevNormalPx,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessLow
            ),
            label = "PrevCorner"
        )
        val prevShape = remember { MutableRoundedShape(prevNormalPx) }
        androidx.compose.material3.Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPreviousClick()
            },
            modifier = Modifier
                .weight(prevWeight)
                .height(metrics.buttonHeight)
                .graphicsLayer {
                    prevShape.radiusPx = prevCornerPx
                    shape = prevShape
                    clip = true
                },
            interactionSource = prevInteraction,
            shape = prevShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = resolvedControlContainer,
                contentColor = contentColor
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_skip_previous),
                    contentDescription = "Previous Song",
                    tint = contentColor,
                    modifier = Modifier.size(metrics.skipIconSize)
                )
            }
        }

        // Play / Pause
        val playDensity = LocalDensity.current
        val radiusPlayingPx = remember(playDensity) { with(playDensity) { 50.dp.toPx() } }
        val radiusPausedPx = remember(playDensity) { with(playDensity) { 18.dp.toPx() } }
        val radiusPressedPx = remember(playDensity) { with(playDensity) { 14.dp.toPx() } }
        val cornerRadiusPx by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (isPlayPressed) radiusPressedPx else if (isPlaying || isProcessing) radiusPlayingPx else radiusPausedPx,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessLow
            ),
            label = "PlayCorner"
        )
        val buttonShape = remember { MutableRoundedShape(radiusPausedPx) }
        val playPauseVisualState = when {
            isProcessing -> PlayPauseVisualState.PROCESSING
            isPlaying -> PlayPauseVisualState.PLAYING
            else -> PlayPauseVisualState.PAUSED
        }
        val playBtnContentColor = playButtonContentColorOverride ?: run {
            val accentLuminance = remember(dynamicAccentColor) {
                androidx.core.graphics.ColorUtils.calculateLuminance(dynamicAccentColor.toArgb())
            }
            if (accentLuminance > 0.40f) Color(0xFF141218) else Color.White
        }
        val wavyStroke = remember(playDensity) {
            Stroke(
                width = with(playDensity) { 4.5.dp.toPx() },
                cap = StrokeCap.Round
            )
        }

        androidx.compose.material3.Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPlayPauseClick()
            },
            modifier = Modifier
                .weight(playWeight)
                .height(metrics.buttonHeight)
                .graphicsLayer {
                    buttonShape.radiusPx = cornerRadiusPx
                    shape = buttonShape
                    clip = true
                },
            interactionSource = playInteraction,
            shape = buttonShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = dynamicAccentColor,
                contentColor = playBtnContentColor
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = playPauseVisualState,
                    transitionSpec = {
                        (scaleIn(
                            initialScale = 0.65f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeIn(tween(180)))
                            .togetherWith(
                                scaleOut(
                                    targetScale = 0.65f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                ) + fadeOut(tween(120))
                            )
                    },
                    label = "PlayPauseIconAnimation"
                ) { visualState ->
                    when (visualState) {
                        PlayPauseVisualState.PROCESSING -> {
                            CircularWavyProgressIndicator(
                                modifier = Modifier.size(metrics.playIconSize.coerceAtLeast(32.dp)),
                                color = playBtnContentColor,
                                trackColor = playBtnContentColor.copy(alpha = 0.30f),
                                stroke = wavyStroke,
                                trackStroke = wavyStroke
                            )
                        }
                        PlayPauseVisualState.PLAYING -> {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_pause),
                                contentDescription = "Pause",
                                tint = playBtnContentColor,
                                modifier = Modifier.size(metrics.playIconSize)
                            )
                        }
                        PlayPauseVisualState.PAUSED -> {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_play),
                                contentDescription = "Play",
                                tint = playBtnContentColor,
                                modifier = Modifier.size(metrics.playIconSize)
                            )
                        }
                    }
                }
            }
        }

        // Next
        val nextDensity = LocalDensity.current
        val nextNormalPx = remember(nextDensity) { with(nextDensity) { 50.dp.toPx() } }
        val nextPressedPx = remember(nextDensity) { with(nextDensity) { 16.dp.toPx() } }
        val nextCornerPx by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (isNextPressed) nextPressedPx else nextNormalPx,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessLow
            ),
            label = "NextCorner"
        )
        val nextShape = remember { MutableRoundedShape(nextNormalPx) }
        androidx.compose.material3.Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onNextClick()
            },
            modifier = Modifier
                .weight(nextWeight)
                .height(metrics.buttonHeight)
                .graphicsLayer {
                    nextShape.radiusPx = nextCornerPx
                    shape = nextShape
                    clip = true
                },
            interactionSource = nextInteraction,
            shape = nextShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = resolvedControlContainer,
                contentColor = contentColor
            ),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_skip_next),
                    contentDescription = "Next Song",
                    tint = contentColor,
                    modifier = Modifier.size(metrics.skipIconSize)
                )
            }
        }
    }

        Spacer(modifier = Modifier.height(if (metrics.isLandscape) 4.dp else 8.dp))
    }
}
