package com.codetrio.spatialflow.ui.library.recap.story.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.motion.blurAlong
import com.codetrio.spatialflow.ui.library.recap.story.shaders.RecapGradientBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexDisplay
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * SpatialFlow's clean Material 3 Expressive Recap opener (Scene 1):
 * - AGSL gradient backdrop tinted from the user's #1 song with soft ambient glow orbs.
 * - Seamless `"SPATIALFLOW"` background word plane (`154dp` / `26dp/s`) synced with the
 *   Library Hub and text-only return exit via `RecapWordClock`.
 * - Pure, minimal center intro lockup (`ic_applogo` icon + `"SpatialFlow"` + `data.year` +
 *   clean `"MUSIC RECAP"` subtitle) without extra pills, badges, or floating song clutter.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpatialFlowOpenerScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    val p = palette.tracks
    val orbSecondary = palette.intro.accent

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        // 1. Rich AGSL luminous backdrop tinted by #1 song palette
        RecapGradientBackdrop(
            topColor = p.topBg,
            midColor = p.midBg,
            bottomColor = p.bottomBg,
            midStop = 0.48f
        )

        // 2. Slow-drifting atmospheric radial glow orbs (Brushes cached once in drawWithCache!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val r1 = size.width * 0.78f
                    val r2 = size.width * 0.85f
                    val orb1Brush = Brush.radialGradient(
                        colors = listOf(p.accent.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset.Zero,
                        radius = r1
                    )
                    val orb2Brush = Brush.radialGradient(
                        colors = listOf(orbSecondary.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset.Zero,
                        radius = r2
                    )
                    onDrawBehind {
                        val sec = timeMs() / 1000.0
                        val w = size.width
                        val h = size.height
                        val x1 = w * (0.20f + 0.14f * sin(sec * 0.65).toFloat())
                        val y1 = h * (0.24f + 0.08f * cos(sec * 0.50).toFloat())
                        val x2 = w * (0.82f + 0.12f * cos(sec * 0.55).toFloat())
                        val y2 = h * (0.76f + 0.08f * sin(sec * 0.60).toFloat())
                        drawContext.canvas.save()
                        drawContext.canvas.translate(x1, y1)
                        drawCircle(brush = orb1Brush, radius = r1, center = Offset.Zero)
                        drawContext.canvas.restore()
                        drawContext.canvas.save()
                        drawContext.canvas.translate(x2, y2)
                        drawCircle(brush = orb2Brush, radius = r2, center = Offset.Zero)
                        drawContext.canvas.restore()
                    }
                }
        )

        // 3. Seamless "SPATIALFLOW" word plane (154dp / 26dp/s matches Hub, Scene 13 & Exit 1:1!)
        SharedGiantWordBackdrop(
            word = "SPATIALFLOW",
            seconds = { RecapWordClock.secondsNow() },
            color = { p.ringInk.copy(alpha = 0.12f) },
            rotationDeg = {
                val seg = RecapMotion.easedSegment(
                    timeMs(),
                    RecapMotion.OPENER_ROW_ENTER_START_MS,
                    RecapMotion.OPENER_ROW_ENTER_END_MS,
                    RecapMotion.HeadingSlideEasing
                )
                RecapMotion.lerp(90f, 0f, seg)
            },
            centerXFrac = {
                val seg = RecapMotion.easedSegment(
                    timeMs(),
                    RecapMotion.OPENER_ROW_ENTER_START_MS,
                    RecapMotion.OPENER_ROW_ENTER_END_MS,
                    RecapMotion.HeadingSlideEasing
                )
                RecapMotion.lerp(RecapExitMotion.PAGE_COLUMN_CENTER_X, 0.50f, seg)
            },
            centerYFrac = { 0.50f },
            rowHalfCount = 4,
            rowFill = { idx ->
                val t = timeMs()
                if (idx == 0) {
                    1f
                } else {
                    val delay = 180L + abs(idx) * 85L
                    val enter = RecapMotion.easedSegment(t, delay, delay + 620L, RecapMotion.HeadingSlideEasing)
                    val exit = RecapMotion.segment(t, durationMs - RecapMotion.OPENER_EXIT_LEAD_MS, durationMs)
                    (enter * (1f - exit)).coerceIn(0f, 1f)
                }
            },
            fontFamily = GoogleSansFlexRecapWide,
            fontSizeDp = 154f,
            speedDpPerSec = 26f
        )

        // 4. Single soft ambient Material 3 halo behind lockup
        MaterialShapeBgAccent(
            polygon = MaterialShapes.SoftBurst,
            color = Color.White.copy(alpha = 0.18f),
            cxFrac = 0.50f,
            cyFrac = 0.48f,
            radiusFrac = 0.46f,
            rotationDeg = { -timeMs() * 0.010f }
        )

        // 5. Fitted 9:16 foreground: clean centered SpatialFlow 2026 Recap intro
        Box(modifier = Modifier.fillMaxSize().fitRecapStage9x16()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_applogo),
                    contentDescription = null,
                    tint = p.ringInk,
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer {
                            val t = timeMs()
                            val e = RecapMotion.easedSegment(t, 60L, 620L, RecapMotion.HeadingSlideEasing)
                            val l = RecapMotion.easedSegment(t, durationMs - 420L, durationMs, RecapMotion.RingExpandEasing)
                            alpha = (e * (1f - l)).coerceIn(0f, 1f)
                            val s = RecapMotion.lerp(0.70f, 1.0f, e) * (1f + 0.12f * l)
                            scaleX = s
                            scaleY = s
                            rotationZ = RecapMotion.lerp(-14f, 0f, e)
                        }
                )

                Spacer(Modifier.height(14.dp))

                SingleLineFitText(
                    text = "SpatialFlow",
                    maxFontSize = 42.sp,
                    minFontSize = 24.sp,
                    style = TextStyle(
                        fontFamily = GoogleSansFlexRecapWide,
                        fontWeight = FontWeight.Black,
                        fontSize = 40.sp,
                        color = p.ringInk,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val t = timeMs()
                            val e = RecapMotion.easedSegment(t, 160L, 740L, RecapMotion.HeadingSlideEasing)
                            val l = RecapMotion.easedSegment(t, durationMs - RecapMotion.OPENER_EXIT_LEAD_MS, durationMs, RecapMotion.RingExpandEasing)
                            alpha = (e * (1f - l)).coerceIn(0f, 1f)
                            translationY = (1f - e) * 28f - l * 34f
                            blurAlong(0f, (1f - e) * 14f + l * 12f)
                        }
                )

                SingleLineFitText(
                    text = data.year.toString(),
                    maxFontSize = 104.sp,
                    minFontSize = 56.sp,
                    style = TextStyle(
                        fontFamily = GoogleSansFlexDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 100.sp,
                        letterSpacing = (-4).sp,
                        color = p.ringInk,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val t = timeMs()
                            val e = RecapMotion.easedSegment(t, 260L, 860L, RecapMotion.HeadingSlideEasing)
                            val l = RecapMotion.easedSegment(t, durationMs - 360L, durationMs, RecapMotion.RingExpandEasing)
                            alpha = (e * (1f - l)).coerceIn(0f, 1f)
                            val sc = RecapMotion.lerp(0.90f, 1.0f, e)
                            scaleX = sc
                            scaleY = sc
                            translationY = (1f - e) * 34f + l * 38f
                            blurAlong(0f, (1f - e) * 16f + l * 12f)
                        }
                )

                Spacer(Modifier.height(10.dp))

                SingleLineFitText(
                    text = "LISTENING RECAP",
                    maxFontSize = 14.sp,
                    minFontSize = 10.sp,
                    style = TextStyle(
                        fontFamily = GoogleSansFlexLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 3.2.sp,
                        color = p.ringInk.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val t = timeMs()
                            val e = RecapMotion.easedSegment(t, 360L, 920L, RecapMotion.HeadingSlideEasing)
                            val l = RecapMotion.easedSegment(t, durationMs - 340L, durationMs, RecapMotion.RingExpandEasing)
                            alpha = (e * (1f - l)).coerceIn(0f, 1f)
                            translationY = (1f - e) * 20f + l * 24f
                        }
                )
            }
        }
    }
}
