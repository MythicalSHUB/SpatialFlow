package com.codetrio.spatialflow.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin


// ─── Reverb: Dampened Waveform with Ambient Glow & Early Reflections ────────

@Composable
fun ReverbRoomVisualizer(
    presetIndex: Int, // 0 = None, 1 = Room, 2 = Hall, 3 = Stadium, 4 = Plate, 5 = Spring
    enabled: Boolean,
    modifier: Modifier = Modifier,
    speed: Float = 1.0f
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    var rotationPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled, speed) {
        if (enabled) {
            val durationNanos = ((6000f / speed).toLong().coerceIn(1500L, 15000L)) * 1_000_000L
            val startNanos = withFrameNanos { it }
            while (true) {
                withFrameNanos { nowNanos ->
                    val elapsed = (nowNanos - startNanos) % durationNanos
                    rotationPhase = (elapsed.toFloat() / durationNanos.toFloat()) * (2f * PI.toFloat())
                }
            }
        } else {
            rotationPhase = 0f
        }
    }

    // Morphing spring weights for each preset
    val roomWeight by animateFloatAsState(
        targetValue = if (enabled && presetIndex == 1) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "reverb_room_weight"
    )
    val hallWeight by animateFloatAsState(
        targetValue = if (enabled && presetIndex == 2) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "reverb_hall_weight"
    )
    val stadiumWeight by animateFloatAsState(
        targetValue = if (enabled && presetIndex == 3) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "reverb_stadium_weight"
    )
    val plateWeight by animateFloatAsState(
        targetValue = if (enabled && presetIndex == 4) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "reverb_plate_weight"
    )
    val springWeight by animateFloatAsState(
        targetValue = if (enabled && presetIndex == 5) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "reverb_spring_weight"
    )

    val density = LocalDensity.current
    val strokeWidth = with(density) { 1.5.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(130.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f
                val domePath = Path()
                val ringPath = Path()
                val restingStroke = Stroke(width = strokeWidth)
                val ambientBrush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.15f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = h * 0.5f
                )
                val cornerX = FloatArray(8)
                val cornerY = FloatArray(8)
                val plateCols = 7
                val plateRows = 5
                val plateX = FloatArray(plateRows * plateCols)
                val plateY = FloatArray(plateRows * plateCols)

                onDrawBehind {
                    val baseColor = if (enabled) primaryColor else onSurfaceVariant.copy(alpha = 0.38f)
                    val phase = if (enabled) rotationPhase else 0f

                    // Ambient radial background glow
                    val totalActiveWeight = (roomWeight + hallWeight + stadiumWeight + plateWeight + springWeight).coerceIn(0f, 1f)
                    if (totalActiveWeight > 0f) {
                        drawCircle(
                            brush = ambientBrush,
                            radius = h * 0.5f,
                            center = Offset(cx, cy),
                            alpha = totalActiveWeight
                        )
                    }

                    // ─── 1. SMALL ROOM: Isometric 3D Studio Chamber with Corner Absorption Nodes ─────
                    if (roomWeight > 0.001f) {
                        val roomScale = (0.7f + 0.3f * roomWeight) * (h * 0.35f)
                        val boxAlpha = 0.85f * roomWeight
                        val outerRx = roomScale * 1.1f
                        val outerRy = roomScale * 0.6f
                        val innerRx = roomScale * 0.6f
                        val innerRy = roomScale * 0.35f

                        cornerX[0] = cx - outerRx; cornerY[0] = cy - outerRy
                        cornerX[1] = cx + outerRx; cornerY[1] = cy - outerRy
                        cornerX[2] = cx + outerRx; cornerY[2] = cy + outerRy
                        cornerX[3] = cx - outerRx; cornerY[3] = cy + outerRy
                        cornerX[4] = cx - innerRx; cornerY[4] = cy - innerRy
                        cornerX[5] = cx + innerRx; cornerY[5] = cy - innerRy
                        cornerX[6] = cx + innerRx; cornerY[6] = cy + innerRy
                        cornerX[7] = cx - innerRx; cornerY[7] = cy + innerRy

                        val nodeRadius = 3.dp.toPx() * roomWeight
                        for (i in 0..3) {
                            val next = (i + 1) % 4
                            val startFront = Offset(cornerX[i], cornerY[i])
                            val endFront = Offset(cornerX[next], cornerY[next])
                            val startBack = Offset(cornerX[i + 4], cornerY[i + 4])
                            val endBack = Offset(cornerX[next + 4], cornerY[next + 4])

                            drawLine(
                                color = baseColor.copy(alpha = boxAlpha),
                                start = startFront,
                                end = endFront,
                                strokeWidth = strokeWidth * 1.2f
                            )
                            drawLine(
                                color = baseColor.copy(alpha = boxAlpha * 0.5f),
                                start = startFront,
                                end = startBack,
                                strokeWidth = strokeWidth * 0.8f
                            )
                            drawLine(
                                color = baseColor.copy(alpha = boxAlpha * 0.4f),
                                start = startBack,
                                end = endBack,
                                strokeWidth = strokeWidth * 0.8f
                            )
                            drawCircle(
                                color = primaryColor.copy(alpha = boxAlpha),
                                radius = nodeRadius,
                                center = startFront
                            )
                        }
                    }

                    // ─── 2. CONCERT HALL: 3D Parabolic Acoustic Cathedral Dome & Stage Ribs ──────────
                    if (hallWeight > 0.001f) {
                        val domeAlpha = 0.85f * hallWeight
                        val ribCount = 8
                        val maxRx = w * 0.35f * hallWeight
                        val maxRy = h * 0.42f * hallWeight

                        for (i in 0 until ribCount) {
                            val progress = i.toFloat() / (ribCount - 1)
                            val rx = maxRx * (0.3f + 0.7f * progress)
                            val ry = maxRy * (0.3f + 0.7f * progress)
                            val pulse = sin(phase * 2f + i * 0.5f) * 4f

                            domePath.rewind()
                            for (step in 0..60) {
                                val a = (step.toFloat() / 60f) * PI.toFloat()
                                val x = cx + (rx + pulse) * cos(a)
                                val y = (cy + maxRy * 0.3f) - (ry + pulse) * sin(a)
                                if (step == 0) domePath.moveTo(x, y) else domePath.lineTo(x, y)
                            }
                            drawPath(
                                path = domePath,
                                color = secondaryColor.copy(alpha = domeAlpha * (0.3f + 0.7f * progress)),
                                style = Stroke(width = strokeWidth * (1f + progress * 0.5f))
                            )
                        }
                        drawLine(
                            color = secondaryColor.copy(alpha = domeAlpha * 0.6f),
                            start = Offset(cx - maxRx, cy + maxRy * 0.35f),
                            end = Offset(cx + maxRx, cy + maxRy * 0.35f),
                            strokeWidth = strokeWidth * 1.5f
                        )
                    }

                    // ─── 3. STADIUM: Open Arena Oval System with Expanding Wavefront Rings ───────────
                    if (stadiumWeight > 0.001f) {
                        val stadiumAlpha = 0.85f * stadiumWeight
                        val ringCount = 5
                        val rxBase = w * 0.38f * stadiumWeight
                        val ryBase = h * 0.35f * stadiumWeight

                        for (r in 0 until ringCount) {
                            val wavePhase = (phase * 1.5f + r * 0.8f) % (2f * PI.toFloat())
                            val expansion = 0.3f + 0.7f * (r.toFloat() / (ringCount - 1))
                            val rx = rxBase * expansion
                            val ry = ryBase * expansion
                            val ringAlpha = stadiumAlpha * (0.2f + 0.8f * abs(sin(wavePhase)))

                            ringPath.rewind()
                            for (step in 0..80) {
                                val angle = (step.toFloat() / 80f) * (2 * PI.toFloat())
                                val x = cx + rx * cos(angle)
                                val y = cy + ry * sin(angle)
                                if (step == 0) ringPath.moveTo(x, y) else ringPath.lineTo(x, y)
                            }
                            ringPath.close()
                            drawPath(
                                path = ringPath,
                                color = tertiaryColor.copy(alpha = ringAlpha),
                                style = Stroke(width = strokeWidth * (1f + (1f - expansion)))
                            )
                        }
                        val beaconRadius = 2.5.dp.toPx() * stadiumWeight
                        for (b in 0 until 12) {
                            val angle = (b.toFloat() / 12f) * (2 * PI).toFloat() + phase * 0.5f
                            val bx = cx + rxBase * cos(angle)
                            val by = cy + ryBase * sin(angle)
                            drawCircle(
                                color = tertiaryColor.copy(alpha = stadiumAlpha * 0.7f),
                                radius = beaconRadius,
                                center = Offset(bx, by)
                            )
                        }
                    }

                    // ─── 4. PLATE: Floating 3D Metallic Matrix Lattice with Vibrating Tension Nodes ──
                    if (plateWeight > 0.001f) {
                        val plateAlpha = 0.85f * plateWeight
                        val spacingX = (w * 0.55f * plateWeight) / (plateCols - 1)
                        val spacingY = (h * 0.5f * plateWeight) / (plateRows - 1)
                        val startX = cx - (plateCols - 1) * spacingX / 2f
                        val startY = cy - (plateRows - 1) * spacingY / 2f
                        val waveAmp = 4.dp.toPx() * plateWeight

                        for (r in 0 until plateRows) {
                            for (c in 0 until plateCols) {
                                val idx = r * plateCols + c
                                val wave = sin(phase * 3f + (r + c) * 0.7f) * waveAmp
                                plateX[idx] = startX + c * spacingX
                                plateY[idx] = startY + r * spacingY + wave
                            }
                        }

                        val nodeRadius = 2.dp.toPx() * plateWeight
                        for (r in 0 until plateRows) {
                            for (c in 0 until plateCols) {
                                val idx = r * plateCols + c
                                val pt = Offset(plateX[idx], plateY[idx])
                                if (c < plateCols - 1) {
                                    val rightIdx = idx + 1
                                    drawLine(
                                        color = primaryColor.copy(alpha = plateAlpha * 0.6f),
                                        start = pt,
                                        end = Offset(plateX[rightIdx], plateY[rightIdx]),
                                        strokeWidth = strokeWidth
                                    )
                                }
                                if (r < plateRows - 1) {
                                    val downIdx = idx + plateCols
                                    drawLine(
                                        color = primaryColor.copy(alpha = plateAlpha * 0.6f),
                                        start = pt,
                                        end = Offset(plateX[downIdx], plateY[downIdx]),
                                        strokeWidth = strokeWidth
                                    )
                                }
                                drawCircle(
                                    color = secondaryColor.copy(alpha = plateAlpha),
                                    radius = nodeRadius,
                                    center = pt
                                )
                            }
                        }
                    }

                    // ─── 5. SPRING: Vertical Dual Interlocking Springs (Accordion Bounce Effect) ─────
                    if (springWeight > 0.001f) {
                        val springAlpha = 0.85f * springWeight
                        val totalCoils = 10
                        val maxSpringHeight = h * 0.72f * springWeight
                        val rx = 16.dp.toPx() * springWeight
                        val springSpacing = 42.dp.toPx() * springWeight
                        val totalSteps = 160
                        val sparkRadius = 2.5.dp.toPx() * springWeight

                        for (sIdx in 0..1) {
                            val springCx = if (sIdx == 0) cx - springSpacing / 2f else cx + springSpacing / 2f
                            val phaseDirection = if (sIdx == 0) 1f else -1f
                            val bouncePhase = phase * 4f * phaseDirection
                            val dynamicHeight = maxSpringHeight * (0.82f + 0.18f * sin(bouncePhase))
                            val startY = cy - dynamicHeight / 2f

                            var prevPt: Offset? = null
                            var prevAlpha = 0f
                            var prevStroke = strokeWidth

                            for (step in 0..totalSteps) {
                                val progress = step.toFloat() / totalSteps.toFloat()
                                val waveCompression = sin(bouncePhase + progress * 8f) * 0.08f
                                val adjustedProgress = (progress + waveCompression).coerceIn(0f, 1f)

                                val py = startY + adjustedProgress * dynamicHeight
                                val angle = progress * totalCoils * (2 * PI).toFloat() + phase * 3f * phaseDirection
                                val px = springCx + rx * cos(angle)
                                val zDepth = sin(angle)

                                val segmentAlpha = springAlpha * (0.35f + 0.65f * ((zDepth + 1f) / 2f))
                                val segmentStroke = strokeWidth * (0.75f + 0.85f * ((zDepth + 1f) / 2f))
                                val currPt = Offset(px, py)

                                if (prevPt != null) {
                                    val lineColor = if (sIdx == 0) primaryColor else secondaryColor
                                    drawLine(
                                        color = lineColor.copy(alpha = (segmentAlpha + prevAlpha) / 2f),
                                        start = prevPt,
                                        end = currPt,
                                        strokeWidth = (segmentStroke + prevStroke) / 2f
                                    )
                                }

                                if (zDepth > 0.92f && step % 12 == 0) {
                                    drawCircle(
                                        color = if (sIdx == 0) primaryColor else tertiaryColor,
                                        radius = sparkRadius,
                                        center = currPt
                                    )
                                }

                                prevPt = currPt
                                prevAlpha = segmentAlpha
                                prevStroke = segmentStroke
                            }

                            drawLine(
                                color = baseColor.copy(alpha = springAlpha * 0.7f),
                                start = Offset(springCx - rx, startY),
                                end = Offset(springCx + rx, startY),
                                strokeWidth = strokeWidth * 1.5f
                            )
                            drawLine(
                                color = baseColor.copy(alpha = springAlpha * 0.7f),
                                start = Offset(springCx - rx, startY + dynamicHeight),
                                end = Offset(springCx + rx, startY + dynamicHeight),
                                strokeWidth = strokeWidth * 1.5f
                            )
                        }
                    }

                    // ─── 0. RESTING / OFF: Subtle Ambient Pulse Wave ──────────────────────────────
                    if (totalActiveWeight < 0.1f) {
                        val restingAlpha = (1f - totalActiveWeight * 10f).coerceIn(0f, 1f) * 0.35f
                        val pulseRadius = (w * 0.2f) + sin(phase * 2f) * 5.dp.toPx()
                        drawCircle(
                            color = baseColor.copy(alpha = restingAlpha),
                            radius = pulseRadius,
                            center = Offset(cx, cy),
                            style = restingStroke
                        )
                    }
                }
            }
    )
}

// ─── Loudness Enhancer: Arc Gauge with Pulse + dB Readout ───────────────────

@Composable
fun LoudnessRingIndicator(
    gain: Float, // 0f..12f
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val coolTeal = MaterialTheme.colorScheme.primary
    val warmAmber = MaterialTheme.colorScheme.tertiary
    val dangerRed = MaterialTheme.colorScheme.error
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val scrimColor = MaterialTheme.colorScheme.scrim
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    val animatedGain by animateFloatAsState(
        targetValue = gain,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "loudness_gain"
    )

    var jitterPhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled, gain) {
        if (enabled && gain > 8f) {
            val durationNanos = 150_000_000L
            val startNanos = withFrameNanos { it }
            while (true) {
                withFrameNanos { nowNanos ->
                    val elapsed = (nowNanos - startNanos) % durationNanos
                    jitterPhase = (elapsed.toFloat() / durationNanos.toFloat()) * (2f * PI.toFloat())
                }
            }
        } else {
            jitterPhase = 0f
        }
    }

    // dB text readout
    val textMeasurer = rememberTextMeasurer()
    val dbText = if (gain > 0f) "+${gain.toInt()} dB" else "0 dB"
    val textStyle = MaterialTheme.typography.labelLarge.copy(
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    val measuredText = remember(dbText, textStyle) { textMeasurer.measure(dbText, textStyle) }

    val density = LocalDensity.current
    val strokeWidthPx = with(density) { 6.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(132.dp)
            .drawWithCache {
                val cx = size.width / 2f
                val cy = size.height * 0.65f
                val radius = size.height * 0.56f
                val arcRect = Size(radius * 2, radius * 2)
                val topLeft = Offset(cx - radius, cy - radius)
                val arcStroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                val coolGlowBrush = Brush.radialGradient(
                    colors = listOf(coolTeal.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius * 1.2f
                )
                val dangerGlowBrush = Brush.radialGradient(
                    colors = listOf(dangerRed.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius * 1.2f
                )

                onDrawBehind {
                    val fraction = (animatedGain / 12f).coerceIn(0f, 1f)
                    val jitter = if (enabled && gain > 8f) {
                        val intensity = ((gain - 8f) / 4f).coerceIn(0f, 1f)
                        sin(jitterPhase * 6f) * 2.2f * intensity
                    } else 0f
                    val activeLerpColor = lerp(coolTeal, dangerRed, fraction)
                    val textColor = if (enabled) activeLerpColor else onSurfaceVariant.copy(alpha = 0.4f)

                    // 1. Draw Backplate Glow (Warm vacuum tube ambiance)
                    if (enabled) {
                        val glowStrength = (0.08f + fraction * 0.08f) / 0.16f
                        if (fraction < 1f) {
                            drawCircle(
                                brush = coolGlowBrush,
                                radius = radius * 1.2f,
                                center = Offset(cx, cy),
                                alpha = glowStrength * (1f - fraction)
                            )
                        }
                        if (fraction > 0f) {
                            drawCircle(
                                brush = dangerGlowBrush,
                                radius = radius * 1.2f,
                                center = Offset(cx, cy),
                                alpha = glowStrength * fraction
                            )
                        }
                    }

                    // 2. Draw Backplate Arc Track (200° sweep)
                    drawArc(
                        color = onSurfaceVariant.copy(alpha = 0.1f),
                        startAngle = 170f,
                        sweepAngle = 200f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcRect,
                        style = arcStroke
                    )

                    // 3. Draw Radial Scale Ticks
                    val tickCount = 13
                    val innerR = radius - 4.dp.toPx()
                    val majorOuterR = radius + 4.dp.toPx()
                    val minorOuterR = radius + 1.5.dp.toPx()
                    val majorStroke = 2.5.dp.toPx()
                    val minorStroke = 1.2.dp.toPx()
                    for (i in 0 until tickCount) {
                        val tickAngle = 170f + i * (200f / (tickCount - 1))
                        val angleRad = Math.toRadians(tickAngle.toDouble())
                        val cosA = cos(angleRad).toFloat()
                        val sinA = sin(angleRad).toFloat()

                        val isWarningTick = i >= 10
                        val tickColor = when {
                            !enabled -> onSurfaceVariant.copy(alpha = 0.2f)
                            isWarningTick -> dangerRed.copy(alpha = 0.8f)
                            else -> coolTeal.copy(alpha = 0.7f)
                        }

                        val outerR = if (i % 3 == 0) majorOuterR else minorOuterR
                        drawLine(
                            color = tickColor,
                            start = Offset(cx + innerR * cosA, cy + innerR * sinA),
                            end = Offset(cx + outerR * cosA, cy + outerR * sinA),
                            strokeWidth = if (i % 3 == 0) majorStroke else minorStroke
                        )
                    }

                    // 4. Draw Active Arc Fill
                    if (enabled && fraction > 0.01f) {
                        drawArc(
                            color = activeLerpColor,
                            startAngle = 170f,
                            sweepAngle = 200f * fraction,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcRect,
                            style = arcStroke
                        )
                    }

                    // 5. Draw Mechanical Needle Pointer
                    val needleAngle = 170f + 200f * fraction + jitter
                    val needleAngleRad = Math.toRadians(needleAngle.toDouble())
                    val needleLength = radius * 0.95f
                    val needleEndX = cx + needleLength * cos(needleAngleRad).toFloat()
                    val needleEndY = cy + needleLength * sin(needleAngleRad).toFloat()

                    if (enabled) {
                        val shadowOffset = 2.5.dp.toPx()
                        drawLine(
                            color = scrimColor.copy(alpha = 0.15f),
                            start = Offset(cx + shadowOffset, cy + shadowOffset),
                            end = Offset(needleEndX + shadowOffset, needleEndY + shadowOffset),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    drawLine(
                        color = if (enabled) activeLerpColor else onSurfaceVariant.copy(alpha = 0.3f),
                        start = Offset(cx, cy),
                        end = Offset(needleEndX, needleEndY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    drawCircle(
                        color = if (enabled) activeLerpColor.copy(alpha = 0.2f) else Color.Transparent,
                        radius = 10.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = if (enabled) primaryColor else onSurfaceVariant.copy(alpha = 0.5f),
                        radius = 6.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = onPrimaryColor,
                        radius = 2.dp.toPx(),
                        center = Offset(cx, cy)
                    )

                    // 6. Center LED Peak Bar segments
                    val segWidth = 8.dp.toPx()
                    val segHeight = 4.dp.toPx()
                    val gap = 4.dp.toPx()
                    val segCount = 7
                    val totalWidth = segCount * segWidth + (segCount - 1) * gap
                    val startX = cx - totalWidth / 2f
                    val segY = size.height - 8.dp.toPx()
                    val cornerR = CornerRadius(1.dp.toPx())

                    for (j in 0 until segCount) {
                        val isActive = enabled && (fraction >= (j.toFloat() / (segCount - 1)))
                        val segColor = when {
                            !isActive -> onSurfaceVariant.copy(alpha = 0.08f)
                            j >= 5 -> dangerRed
                            j >= 3 -> warmAmber
                            else -> coolTeal
                        }
                        drawRoundRect(
                            color = segColor,
                            topLeft = Offset(startX + j * (segWidth + gap), segY),
                            size = Size(segWidth, segHeight),
                            cornerRadius = cornerR
                        )
                    }

                    // 7. Center dB Readout
                    drawText(
                        textLayoutResult = measuredText,
                        color = textColor,
                        topLeft = Offset(
                            cx - measuredText.size.width / 2f,
                            cy + radius * 0.28f - measuredText.size.height / 2f
                        )
                    )
                }
            }
    )
}

// ─── Stereo Balance: Speaker Icons with Constant-Power Panning ──────────────

@Composable
fun BalanceChannelMeter(
    balancePosition: Float, // -50..50
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val animatedBalance by animateFloatAsState(
        targetValue = balancePosition,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "balance_pos"
    )

    var waveOffsetFraction by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        if (enabled) {
            val durationNanos = 1_200_000_000L
            val startNanos = withFrameNanos { it }
            while (true) {
                withFrameNanos { nowNanos ->
                    val elapsed = (nowNanos - startNanos) % durationNanos
                    waveOffsetFraction = elapsed.toFloat() / durationNanos.toFloat()
                }
            }
        } else {
            waveOffsetFraction = 0f
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(96.dp)
            .padding(horizontal = 8.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f
                val stroke15 = Stroke(width = 1.5.dp.toPx())
                val sweetSpotStroke = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                )
                val glowRadius = 24.dp.toPx()
                val nodeGlowBrush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset.Zero,
                    radius = glowRadius
                )

                onDrawBehind {
                    val normalizedBalance = (animatedBalance / 50f).coerceIn(-1f, 1f)
                    val panAngle = (PI.toFloat() / 4f) * (normalizedBalance + 1f)
                    val leftIntensity = if (enabled) cos(panAngle) else 0.3f
                    val rightIntensity = if (enabled) sin(panAngle) else 0.3f

                    val gridColor = onSurfaceVariant.copy(alpha = 0.05f)
                    drawLine(
                        color = gridColor,
                        start = Offset(24.dp.toPx(), cy),
                        end = Offset(w - 24.dp.toPx(), cy),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = gridColor,
                        start = Offset(cx, 8.dp.toPx()),
                        end = Offset(cx, h - 8.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )

                    val listenerColor = if (enabled) primaryColor.copy(alpha = 0.15f) else onSurfaceVariant.copy(alpha = 0.1f)
                    drawCircle(
                        color = listenerColor,
                        radius = 16.dp.toPx(),
                        center = Offset(cx, cy),
                        style = sweetSpotStroke
                    )
                    drawCircle(
                        color = if (enabled) primaryColor.copy(alpha = 0.7f) else onSurfaceVariant.copy(alpha = 0.4f),
                        radius = 5.dp.toPx(),
                        center = Offset(cx, cy)
                    )

                    val leftSpeakerX = 16.dp.toPx()
                    val rightSpeakerX = w - 16.dp.toPx()
                    val spkHalfW = 6.dp.toPx()
                    val spkHalfH = 12.dp.toPx()
                    val spkSize = Size(12.dp.toPx(), 24.dp.toPx())
                    val spkCorner = CornerRadius(4.dp.toPx())

                    drawRoundRect(
                        color = if (enabled) primaryColor.copy(alpha = 0.1f + leftIntensity * 0.2f) else onSurfaceVariant.copy(alpha = 0.08f),
                        topLeft = Offset(leftSpeakerX - spkHalfW, cy - spkHalfH),
                        size = spkSize,
                        cornerRadius = spkCorner
                    )
                    drawRoundRect(
                        color = if (enabled) primaryColor.copy(alpha = leftIntensity) else onSurfaceVariant.copy(alpha = 0.3f),
                        topLeft = Offset(leftSpeakerX - spkHalfW, cy - spkHalfH),
                        size = spkSize,
                        cornerRadius = spkCorner,
                        style = stroke15
                    )

                    drawRoundRect(
                        color = if (enabled) primaryColor.copy(alpha = 0.1f + rightIntensity * 0.2f) else onSurfaceVariant.copy(alpha = 0.08f),
                        topLeft = Offset(rightSpeakerX - spkHalfW, cy - spkHalfH),
                        size = spkSize,
                        cornerRadius = spkCorner
                    )
                    drawRoundRect(
                        color = if (enabled) primaryColor.copy(alpha = rightIntensity) else onSurfaceVariant.copy(alpha = 0.3f),
                        topLeft = Offset(rightSpeakerX - spkHalfW, cy - spkHalfH),
                        size = spkSize,
                        cornerRadius = spkCorner,
                        style = stroke15
                    )

                    if (enabled) {
                        val maxWaveRadius = cx - leftSpeakerX - 8.dp.toPx()
                        val waveCount = 3
                        for (i in 0 until waveCount) {
                            val progress = (waveOffsetFraction + i.toFloat() / waveCount) % 1f
                            val r = progress * maxWaveRadius
                            val waveAlpha = (1f - progress) * 0.45f

                            if (leftIntensity > 0.05f) {
                                drawArc(
                                    color = primaryColor.copy(alpha = waveAlpha * leftIntensity),
                                    startAngle = -45f,
                                    sweepAngle = 90f,
                                    useCenter = false,
                                    topLeft = Offset(leftSpeakerX - r, cy - r),
                                    size = Size(r * 2f, r * 2f),
                                    style = stroke15
                                )
                            }
                            if (rightIntensity > 0.05f) {
                                drawArc(
                                    color = primaryColor.copy(alpha = waveAlpha * rightIntensity),
                                    startAngle = 135f,
                                    sweepAngle = 90f,
                                    useCenter = false,
                                    topLeft = Offset(rightSpeakerX - r, cy - r),
                                    size = Size(r * 2f, r * 2f),
                                    style = stroke15
                                )
                            }
                        }
                    }

                    val nodeX = cx + (cx - leftSpeakerX - 24.dp.toPx()) * normalizedBalance
                    val nodeY = cy

                    if (enabled) {
                        translate(left = nodeX, top = nodeY) {
                            drawCircle(
                                brush = nodeGlowBrush,
                                radius = glowRadius,
                                center = Offset.Zero
                            )
                        }
                        drawCircle(
                            color = primaryColor,
                            radius = 6.dp.toPx(),
                            center = Offset(nodeX, nodeY)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 2.5.dp.toPx(),
                            center = Offset(nodeX, nodeY)
                        )
                    } else {
                        drawCircle(
                            color = onSurfaceVariant.copy(alpha = 0.3f),
                            radius = 5.dp.toPx(),
                            center = Offset(nodeX, nodeY)
                        )
                    }
                }
            }
    )
}



// ─── Playback Speed: Vinyl Turntable & Scrolling Time-Stretch Waveform ──────

@Composable
fun SpeedDialVisualizer(
    speed: Float, // 0.5..2.0
    enabled: Boolean,
    isPitchMatched: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    // Continuous, frame-aligned delta accumulation loop to handle dynamic speed changes smoothly without jumping
    var phase by remember { mutableFloatStateOf(0f) }
    var wobblePhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled, speed) {
        if (enabled) {
            var lastTime = withFrameNanos { it }
            val startNanos = lastTime
            val wobbleDurationNanos = 600_000_000L
            while (true) {
                withFrameNanos { time ->
                    val deltaSeconds = (time - lastTime) / 1_000_000_000f
                    lastTime = time
                    val rate = (2f * PI.toFloat() / 1.8f) * speed
                    phase = (phase + rate * deltaSeconds) % (2f * PI.toFloat())

                    val wobbleElapsed = (time - startNanos) % wobbleDurationNanos
                    wobblePhase = (wobbleElapsed.toFloat() / wobbleDurationNanos.toFloat()) * (2f * PI.toFloat())
                }
            }
        } else {
            wobblePhase = 0f
        }
    }

    val waveColor = when {
        !enabled -> onSurfaceVariant.copy(alpha = 0.2f)
        !isPitchMatched -> tertiaryColor // Vinyl mode: warm tint
        else -> primaryColor
    }

    val vinylDiscColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val vinylGrooveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    val vinylSpindleColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val midY = h / 2f
                val recordRadius = h * 0.46f
                val recordCenterX = w / 2f
                val recordCenterY = midY
                val recordCenter = Offset(recordCenterX, recordCenterY)
                val platterStroke = Stroke(width = 1.5.dp.toPx())
                val grooveStroke = Stroke(width = 1f)
                val glowBrush = Brush.radialGradient(
                    colors = listOf(waveColor.copy(alpha = 0.15f), Color.Transparent),
                    center = recordCenter,
                    radius = recordRadius * 1.3f
                )

                onDrawBehind {
                    val platterColor = onSurfaceVariant.copy(alpha = 0.15f)

                    if (enabled) {
                        drawCircle(
                            brush = glowBrush,
                            radius = recordRadius * 1.3f,
                            center = recordCenter
                        )
                    }

                    drawCircle(
                        color = platterColor,
                        radius = recordRadius,
                        center = recordCenter,
                        style = platterStroke
                    )

                    drawCircle(
                        color = vinylDiscColor,
                        radius = recordRadius - 2.dp.toPx(),
                        center = recordCenter
                    )

                    if (enabled) {
                        drawCircle(color = vinylGrooveColor, radius = recordRadius * 0.8f, center = recordCenter, style = grooveStroke)
                        drawCircle(color = vinylGrooveColor, radius = recordRadius * 0.65f, center = recordCenter, style = grooveStroke)
                        drawCircle(color = vinylGrooveColor, radius = recordRadius * 0.5f, center = recordCenter, style = grooveStroke)
                    }

                    drawCircle(
                        color = waveColor.copy(alpha = if (enabled) 0.85f else 0.35f),
                        radius = recordRadius * 0.32f,
                        center = recordCenter
                    )

                    drawCircle(
                        color = vinylSpindleColor,
                        radius = recordRadius * 0.08f,
                        center = recordCenter
                    )

                    if (enabled) {
                        val indicatorRadius = recordRadius * 0.62f
                        val indX = recordCenterX + indicatorRadius * cos(phase)
                        val indY = recordCenterY + indicatorRadius * sin(phase)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.9f),
                            radius = 2.dp.toPx(),
                            center = Offset(indX, indY)
                        )
                    }

                    val pivotX = recordCenterX + recordRadius + 8.dp.toPx()
                    val pivotY = recordCenterY - recordRadius + 4.dp.toPx()

                    val targetX = if (enabled) recordCenterX + recordRadius * 0.6f * cos(0.2f) else pivotX - 3.dp.toPx()
                    val targetY = if (enabled) recordCenterY + recordRadius * 0.6f * sin(0.2f) else pivotY + 22.dp.toPx()

                    val jitter = if (enabled && !isPitchMatched) {
                        sin(wobblePhase * 4f) * 0.6.dp.toPx()
                    } else 0f

                    drawLine(
                        color = if (enabled) onSurfaceVariant else onSurfaceVariant.copy(alpha = 0.4f),
                        start = Offset(pivotX, pivotY),
                        end = Offset(targetX + jitter, targetY + jitter),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    drawCircle(
                        color = waveColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(targetX + jitter, targetY + jitter)
                    )

                    drawCircle(
                        color = onSurfaceVariant.copy(alpha = 0.8f),
                        radius = 3.5.dp.toPx(),
                        center = Offset(pivotX, pivotY)
                    )
                }
            }
    )
}

// ─── 8D Audio: Headphone Listener with Orbiting Glowing Sound Node ──────────

@Composable
fun Spatial3DVisualizer(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = lifecycleOwner) {
        isResumed = true
        onPauseOrDispose { isResumed = false }
    }

    val waveProgressState = if (enabled && isResumed) {
        val transition = rememberInfiniteTransition(label = "3DSpatialTransition")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "3DSpatialWave"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val breatheScaleState = if (enabled && isResumed) {
        val transition = rememberInfiniteTransition(label = "3DBreatheTransition")
        transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "3DBreathe"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    val density = LocalDensity.current
    val headRadius = with(density) { 12.dp.toPx() }
    val maxStageRadius = with(density) { 46.dp.toPx() }
    val arcStroke = with(density) { 2.dp.toPx() }
    val guideStroke = with(density) { 1.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(116.dp)
            .drawWithCache {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val arcStrokeObj = Stroke(width = arcStroke, cap = StrokeCap.Round)
                val headStrokeObj = Stroke(width = arcStroke)
                val guideStrokeObj = Stroke(width = guideStroke)
                val headGlowRadius = headRadius * 2.4f
                val headGlowBrush = Brush.radialGradient(
                    colors = listOf(
                        tertiaryColor.copy(alpha = if (enabled) 0.28f else 0.06f),
                        Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = headGlowRadius
                )

                onDrawBehind {
                    val waveProgress = waveProgressState.value
                    val breatheScale = breatheScaleState.value
                    val activeColor = if (enabled) primaryColor else onSurfaceVariant.copy(alpha = 0.35f)

                    val guideColor = onSurfaceVariant.copy(alpha = 0.08f)
                    drawCircle(
                        color = guideColor,
                        radius = maxStageRadius,
                        center = Offset(cx, cy),
                        style = guideStrokeObj
                    )
                    drawLine(
                        color = guideColor,
                        start = Offset(cx - maxStageRadius - 12f, cy),
                        end = Offset(cx + maxStageRadius + 12f, cy),
                        strokeWidth = guideStroke
                    )

                    val waveCount = 3
                    for (i in 0 until waveCount) {
                        val phase = (waveProgress + i.toFloat() / waveCount) % 1f
                        val radius = headRadius + (maxStageRadius - headRadius) * phase
                        val alpha = (1f - phase).coerceIn(0f, 1f) * if (enabled) 0.75f else 0.2f
                        val waveColor = lerp(primaryColor, secondaryColor, phase).copy(alpha = alpha)
                        val arcSize = Size(radius * 2f, radius * 2f)
                        val topLeft = Offset(cx - radius, cy - radius)

                        drawArc(
                            color = waveColor,
                            startAngle = 125f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = arcStrokeObj
                        )
                        drawArc(
                            color = waveColor,
                            startAngle = -55f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = arcStrokeObj
                        )
                    }

                    translate(left = cx, top = cy) {
                        scale(scaleX = breatheScale, scaleY = breatheScale, pivot = Offset.Zero) {
                            drawCircle(
                                brush = headGlowBrush,
                                radius = headGlowRadius,
                                center = Offset.Zero
                            )
                        }
                    }
                    drawCircle(
                        color = activeColor,
                        radius = headRadius * breatheScale,
                        center = Offset(cx, cy),
                        style = headStrokeObj
                    )
                    drawCircle(
                        color = activeColor.copy(alpha = if (enabled) 0.85f else 0.35f),
                        radius = headRadius * 0.38f * breatheScale,
                        center = Offset(cx, cy)
                    )
                }
            }
    )
}

@Composable
fun Spatial8DVisualizer(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    speedHz: Float = 0.15f
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = lifecycleOwner) {
        isResumed = true
        onPauseOrDispose { isResumed = false }
    }

    val durationMs = ((1.0f / speedHz.coerceIn(0.03f, 0.40f)) * 1000f).toInt().coerceIn(1500, 20000)
    val rotationAngleState: androidx.compose.runtime.State<Float>
    val waveOffsetState: androidx.compose.runtime.State<Float>
    val pulseScaleState: androidx.compose.runtime.State<Float>
    if (enabled && isResumed) {
        val transition = rememberInfiniteTransition(label = "8DInfiniteTransition")
        rotationAngleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = durationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "8DRotation"
        )
        waveOffsetState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "8DWave"
        )
        pulseScaleState = transition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "8DPulse"
        )
    } else {
        rotationAngleState = remember { mutableFloatStateOf(0f) }
        waveOffsetState = remember { mutableFloatStateOf(0f) }
        pulseScaleState = remember { mutableFloatStateOf(1f) }
    }

    val density = LocalDensity.current
    val headRadius = with(density) { 14.dp.toPx() }
    val orbitRadius = with(density) { 38.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(116.dp)
            .drawWithCache {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outerDashStroke = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )
                val innerDashStroke = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                )
                val headStroke = Stroke(width = 1.5.dp.toPx())
                val waveRingStroke = Stroke(width = 1.2.dp.toPx())
                val nodeGlowRadius = 16.dp.toPx()
                val nodeGlowBrush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset.Zero,
                    radius = nodeGlowRadius
                )

                onDrawBehind {
                    val activeColor = primaryColor
                    val inactiveColor = onSurfaceVariant.copy(alpha = 0.3f)
                    val currentColor = if (enabled) activeColor else inactiveColor

                    val radarColor = onSurfaceVariant.copy(alpha = 0.05f)
                    drawCircle(
                        color = radarColor,
                        radius = orbitRadius,
                        center = Offset(cx, cy),
                        style = outerDashStroke
                    )
                    drawCircle(
                        color = radarColor,
                        radius = orbitRadius * 0.6f,
                        center = Offset(cx, cy),
                        style = innerDashStroke
                    )
                    drawLine(
                        color = radarColor,
                        start = Offset(cx - orbitRadius - 10.dp.toPx(), cy),
                        end = Offset(cx + orbitRadius + 10.dp.toPx(), cy),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = radarColor,
                        start = Offset(cx, cy - orbitRadius - 10.dp.toPx()),
                        end = Offset(cx, cy + orbitRadius + 10.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )

                    val pulseScale = pulseScaleState.value
                    val rotationAngle = rotationAngleState.value
                    val waveOffset = waveOffsetState.value
                    val currentPulse = if (enabled) pulseScale else 1f
                    val currentHeadRadius = headRadius * currentPulse

                    drawCircle(
                        color = currentColor.copy(alpha = if (enabled) 0.1f else 0.05f),
                        radius = currentHeadRadius,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = currentColor.copy(alpha = if (enabled) 0.6f else 0.3f),
                        radius = currentHeadRadius,
                        center = Offset(cx, cy),
                        style = headStroke
                    )

                    val earcupW = 4.dp.toPx() * currentPulse
                    val earcupH = 12.dp.toPx() * currentPulse
                    val earcupRadius = CornerRadius(1.5.dp.toPx())

                    drawRoundRect(
                        color = currentColor,
                        topLeft = Offset(cx - currentHeadRadius - earcupW, cy - earcupH / 2f),
                        size = Size(earcupW, earcupH),
                        cornerRadius = earcupRadius
                    )
                    drawRoundRect(
                        color = currentColor,
                        topLeft = Offset(cx + currentHeadRadius, cy - earcupH / 2f),
                        size = Size(earcupW, earcupH),
                        cornerRadius = earcupRadius
                    )

                    val bandRect = Size((currentHeadRadius + earcupW / 2f) * 2f, (currentHeadRadius + earcupW / 2f) * 2f)
                    drawArc(
                        color = currentColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(cx - currentHeadRadius - earcupW / 2f, cy - currentHeadRadius - earcupW / 2f),
                        size = bandRect,
                        style = headStroke
                    )

                    val angleRad = if (enabled) Math.toRadians(rotationAngle.toDouble()) else Math.toRadians(-90.0)
                    val nodeX = cx + orbitRadius * cos(angleRad).toFloat()
                    val nodeY = cy + orbitRadius * sin(angleRad).toFloat()

                    if (enabled) {
                        val trailCount = 5
                        for (i in 1..trailCount) {
                            val trailAngleRad = Math.toRadians((rotationAngle - i * 8f).toDouble())
                            val tx = cx + orbitRadius * cos(trailAngleRad).toFloat()
                            val ty = cy + orbitRadius * sin(trailAngleRad).toFloat()
                            val trailAlpha = 0.5f * (1f - i.toFloat() / trailCount)
                            val trailSize = 4.dp.toPx() * (1f - 0.15f * i)

                            drawCircle(
                                color = secondaryColor.copy(alpha = trailAlpha),
                                radius = trailSize,
                                center = Offset(tx, ty)
                            )
                        }

                        val waveCount = 2
                        val maxWaveRadius = 24.dp.toPx()
                        for (wIndex in 0 until waveCount) {
                            val wProgress = (waveOffset + wIndex.toFloat() / waveCount) % 1f
                            val wr = wProgress * maxWaveRadius
                            val wAlpha = (1f - wProgress) * 0.4f

                            drawCircle(
                                color = primaryColor.copy(alpha = wAlpha),
                                radius = wr,
                                center = Offset(nodeX, nodeY),
                                style = waveRingStroke
                            )
                        }

                        translate(left = nodeX, top = nodeY) {
                            drawCircle(
                                brush = nodeGlowBrush,
                                radius = nodeGlowRadius,
                                center = Offset.Zero
                            )
                        }

                        drawCircle(
                            color = primaryColor,
                            radius = 6.dp.toPx(),
                            center = Offset(nodeX, nodeY)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 2.5.dp.toPx(),
                            center = Offset(nodeX, nodeY)
                        )
                    } else {
                        drawCircle(
                            color = inactiveColor,
                            radius = 4.dp.toPx(),
                            center = Offset(nodeX, nodeY)
                        )
                    }
                }
            }
    )
}

