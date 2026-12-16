package com.codetrio.spatialflow.ui.player.betterlyrics

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * BetterLyrics Header Marquee with 20px left & right alpha gradient fade masks.
 * Matches .blyrics-pip-header and --blyrics-pip-marquee-fade: 20px from BetterLyrics 3.0.1.
 */
@Composable
fun BetterLyricsHeaderMarquee(
    title: String,
    artist: String,
    contentColor: Color,
    modifier: Modifier = Modifier,
    fadeWidth: Dp = 20.dp
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val w = size.width
                    val fadeBrush = if (w > 0f) {
                        val fadePx = fadeWidth.toPx().coerceAtMost(w * 0.25f)
                        val leftRatio = (fadePx / w).coerceIn(0f, 0.5f)
                        val rightRatio = (1f - (fadePx / w)).coerceIn(leftRatio, 1f)
                        Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            leftRatio to Color.Black,
                            rightRatio to Color.Black,
                            1.0f to Color.Transparent
                        )
                    } else {
                        null
                    }
                    onDrawWithContent {
                        drawContent()
                        if (fadeBrush != null) {
                            drawRect(
                                brush = fadeBrush,
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
                }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 22.sp
                    ),
                    color = contentColor,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 2000,
                            velocity = 30.dp
                        )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        lineHeight = 18.sp
                    ),
                    color = contentColor.copy(alpha = 0.75f),
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 2500,
                            velocity = 25.dp
                        )
                )
            }
        }
    }
}

