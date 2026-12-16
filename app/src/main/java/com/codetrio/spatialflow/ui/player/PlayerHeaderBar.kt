package com.codetrio.spatialflow.ui.player

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.components.LiquidGlassActionButton
import com.codetrio.spatialflow.ui.components.LiquidGlassActionPill
import com.codetrio.spatialflow.ui.components.LiquidGlassConfig
import com.codetrio.spatialflow.ui.components.LiquidGlassPillIconButton
import com.codetrio.spatialflow.ui.player.video.VideoOpticalPill
import com.codetrio.spatialflow.ui.settings.ExpressiveConnectedButtonGroup
import com.codetrio.spatialflow.ui.theme.observeKey
import com.shashwat.liquidass.Backdrop
import dev.chrisbanes.haze.HazeState

@Composable
fun VideoSongSwitchPill(
    isVideoModeEnabled: Boolean,
    onVideoModeChanged: (Boolean) -> Unit,
    contentColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null
) {
    val effectiveContentColor = if (contentColor != Color.Unspecified) contentColor else MaterialTheme.colorScheme.onSurface
    LiquidGlassActionPill(
        backdrop = backdrop,
        hazeState = hazeState,
        modifier = modifier
    ) {
        ExpressiveConnectedButtonGroup(
            items = listOf(false, true),
            selectedItem = isVideoModeEnabled,
            onItemSelected = onVideoModeChanged,
            buttonHeight = 36.dp,
            modifier = Modifier.width(184.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            animatePressing = false
        ) { isVideo, checked ->
            val itemColor = if (checked) effectiveContentColor else effectiveContentColor.copy(alpha = 0.70f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (!isVideo) Icons.Rounded.MusicNote else Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = itemColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (!isVideo) "Song" else "Video",
                    style = MaterialTheme.typography.labelMedium,
                    color = itemColor,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

/**
 * Top header bar of the Full Player.
 *
 * - **Left**: Optical collapse/back icon button with true Liquid Glass.
 * - **Center**: If the current track has a video counterpart, displays the [ 🎵 Song | 🎬 Video ] segmented switch pill.
 *               Otherwise shows "NOW PLAYING" (hidden when canvas is active).
 *               In lyrics mode shows the current song title + artist, sliding in from the left.
 * - **Right**: Optical ⋮ options menu with true Liquid Glass.
 *
 * Adapts optical surfaces dynamically to Appearance Settings (Liquid Glass vs Frosted Haze vs Solid).
 */
@Composable
fun PlayerHeaderBar(
    isLyricsModeEnabled: Boolean,
    hasImmersiveArt: Boolean = false,
    currentSong: SongItem?,
    lyricsProgressAnim: Animatable<Float, AnimationVector1D>,
    contentColor: Color,
    contentSecondary: Color,
    onCollapse: () -> Unit,
    onLyricsModeChanged: (Boolean) -> Unit,
    onShowPlayerOptions: () -> Unit,
    onShowLyricsOptions: () -> Unit,
    modifier: Modifier = Modifier,
    isVideoModeEnabled: Boolean = false,
    onVideoModeChanged: ((Boolean) -> Unit)? = null,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    surfaceColor: Color = Color.Unspecified,
    tintColor: Color = Color.Unspecified,
    borderStartColor: Color = Color.Unspecified,
    borderEndColor: Color = Color.Unspecified,
) {
    val isLight = contentColor != Color.White && contentColor.luminance() < 0.5f
    val resolvedSurface = if (surfaceColor != Color.Unspecified) {
        surfaceColor
    } else if (isLight) {
        Color.White.copy(alpha = 0.24f)
    } else {
        Color.Black.copy(alpha = 0.18f)
    }
    val resolvedTint = if (tintColor != Color.Unspecified) {
        tintColor
    } else if (isLight) {
        Color.Black.copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.10f)
    }
    val resolvedBorderStart = if (borderStartColor != Color.Unspecified) {
        borderStartColor
    } else if (isLight) {
        Color.Black.copy(alpha = 0.30f)
    } else {
        Color.White.copy(alpha = 0.42f)
    }
    val resolvedBorderEnd = if (borderEndColor != Color.Unspecified) {
        borderEndColor
    } else if (isLight) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }
    val topButtonConfig = remember(
        contentColor,
        resolvedSurface,
        resolvedTint,
        resolvedBorderStart,
        resolvedBorderEnd
    ) {
        LiquidGlassConfig(
            blurRadius = 16.dp,
            glassBodyColor = resolvedSurface,
            tintColor = resolvedTint,
            contentColor = contentColor,
            shape = CircleShape,
            borderWidth = 0.dp,
            borderBrush = null
        )
    }

    val progress = lyricsProgressAnim.value.coerceIn(0f, 1f)
    // Lyrics header alignment: 60.dp art at 36.dp X + 18.dp gap:
    // FullPlayer has 16.dp horizontal screenMargin, so 36 - 16 + 60 + 18 = 98.dp from bar start.
    val barHeight = lerp(56.dp, 68.dp, progress)
    val leftSlotWidth = lerp(56.dp, 98.dp, progress)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Optical collapse / back arrow (fades out as floating 60.dp art lands at 36.dp)
        Box(
            modifier = Modifier
                .width(leftSlotWidth)
                .height(barHeight),
            contentAlignment = Alignment.CenterStart
        ) {
            val isButtonVisible = progress < 1f || isVideoModeEnabled
            if (isButtonVisible) {
                Box(
                    modifier = Modifier.size(56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LiquidGlassActionButton(
                        onClick = {
                            if (isLyricsModeEnabled) {
                                onLyricsModeChanged(false)
                            } else {
                                onCollapse()
                            }
                        },
                        icon = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isLyricsModeEnabled) "Exit Lyrics" else "Collapse Player",
                        size = 42.dp,
                        iconSize = 24.dp,
                        hazeState = hazeState,
                        backdrop = backdrop,
                        config = topButtonConfig,
                        modifier = Modifier.graphicsLayer {
                            alpha = if (isVideoModeEnabled) 1f else (1f - progress).coerceIn(0f, 1f)
                        }
                    )
                }
            }
        }

        // Center: context-sensitive title area / [ Song | Video ] switch
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center
        ) {
            // Lyrics mode: song title + artist (Title = 18.sp, Artist = 14.sp)
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = lyricsProgressAnim.value
                        alpha = p.coerceIn(0f, 1f)
                        translationX = -12.dp.toPx() * (1f - p)
                    }
            ) {
                Text(
                    text = currentSong?.title ?: "Unknown Title",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    modifier = Modifier.basicMarqueeWithFadedEdges(edgeWidth = 8.dp, initialDelayMillis = 3000)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = currentSong?.artist ?: "Unknown Artist",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = contentSecondary,
                    maxLines = 1,
                    modifier = Modifier.basicMarqueeWithFadedEdges(edgeWidth = 8.dp, initialDelayMillis = 3000)
                )
            }

            // Standard mode: "NOW PLAYING" (Video toggle moved to Player Options Sheet)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val progress = lyricsProgressAnim.value
                        alpha = (1f - progress).coerceIn(0f, 1f)
                        translationY = 12.dp.toPx() * progress
                    },
                contentAlignment = Alignment.Center
            ) {
                if (!hasImmersiveArt) {
                    Text(
                        text = "NOW PLAYING",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                }
            }
        }

        // Right: Optical options menu with true Liquid Glass
        Box(
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center
        ) {
            LiquidGlassActionButton(
                onClick = {
                    if (isLyricsModeEnabled) onShowLyricsOptions() else onShowPlayerOptions()
                },
                icon = Icons.Rounded.MoreVert,
                contentDescription = if (isLyricsModeEnabled) "Lyrics Options" else "Player Options",
                size = 42.dp,
                iconSize = 22.dp,
                hazeState = hazeState,
                backdrop = backdrop,
                config = topButtonConfig
            )
        }
    }
}
