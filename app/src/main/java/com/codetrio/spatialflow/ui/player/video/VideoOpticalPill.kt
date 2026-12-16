package com.codetrio.spatialflow.ui.player.video

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Brush
import com.codetrio.spatialflow.ui.components.LiquidGlassConfig
import com.codetrio.spatialflow.ui.components.LiquidGlassActionPill
import com.shashwat.liquidass.Backdrop
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect

/**
 * Optical surface capsule that dynamically morphs between:
 * 1. Liquid Glass (Kyant backdrop refractive lens + specular highlight border, 0 tint)
 * 2. Frosted Glass Blur (Haze blur 24dp + translucent body, 0 tint)
 * 3. Solid State Surface (Clean neutral dark surface, 0 tint)
 * based strictly on the user's Appearance Settings.
 */
@Composable
fun VideoOpticalPill(
    allInOneLiquidGlass: Boolean,
    navigationBlur: Boolean,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    contentPadding: Dp = 4.dp,
    content: @Composable RowScope.() -> Unit
) {
    when {
        allInOneLiquidGlass -> {
            val untintedConfig = remember(shape) {
                LiquidGlassConfig(
                    blurRadius = 24.dp,
                    glassBodyColor = Color.Black.copy(alpha = 0.45f),
                    tintColor = Color.Transparent, // Zero color tint for video
                    contentColor = Color.White,
                    shape = shape,
                    borderWidth = 1.dp,
                    borderBrush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.35f),
                            Color.White.copy(alpha = 0.08f)
                        )
                    )
                )
            }
            LiquidGlassActionPill(
                backdrop = backdrop,
                hazeState = hazeState,
                shape = shape,
                config = untintedConfig,
                modifier = modifier
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = contentPadding),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }
        navigationBlur && hazeState != null -> {
            val hazeStyle = remember {
                HazeStyle(
                    backgroundColor = Color.Black.copy(alpha = 0.50f),
                    blurRadius = 24.dp,
                    tint = HazeDefaults.tint(Color.Transparent), // Zero color tint for video
                    noiseFactor = 0f
                )
            }
            Row(
                modifier = modifier
                    .clip(shape)
                    .hazeEffect(state = hazeState, style = hazeStyle)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
                    .padding(horizontal = contentPadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
        else -> {
            // 100% Solid State neutral dark surface (no colored tint)
            Row(
                modifier = modifier
                    .clip(shape)
                    .background(Color(0xFF16161E).copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), shape)
                    .padding(horizontal = contentPadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

