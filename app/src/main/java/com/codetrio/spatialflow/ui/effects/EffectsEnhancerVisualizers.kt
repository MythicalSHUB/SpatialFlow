package com.codetrio.spatialflow.ui.effects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.audio.dsp.BiquadCoeffs
import com.codetrio.spatialflow.audio.dsp.CrossfeedPreset
import com.codetrio.spatialflow.audio.dsp.EffectsLiveMeters
import com.codetrio.spatialflow.audio.dsp.EffectsSettingsState
import com.codetrio.spatialflow.audio.dsp.EqualizerDefaults
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Exact 64-bit RBJ frequency response curve drawn via `drawWithCache` + `Path.rewind()`
 * into pre-allocated primitive arrays (zero GC churn inside draw loop).
 */
@Composable
fun EqResponseCurveCanvas(
    settings: EffectsSettingsState,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val zeroLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val curveColor = if (active) primary else MaterialTheme.colorScheme.outline

    val sampleCount = 96
    val freqs = remember {
        FloatArray(sampleCount) { i ->
            val t = i.toDouble() / (sampleCount - 1)
            (20.0 * (1000.0).pow(t)).toFloat() // 20 Hz .. 20 kHz log scale
        }
    }
    val outDb = remember { FloatArray(sampleCount) }
    val scratch = remember { ArrayList<BiquadCoeffs>(36) }
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .drawWithCache {
                val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                val dashStroke = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                )
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(
                        curveColor.copy(alpha = if (active) 0.34f else 0.10f),
                        primaryContainer.copy(alpha = 0.02f)
                    )
                )
                onDrawBehind {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.5f

                    // Grid lines (+6, 0, -6 dB)
                    drawLine(gridColor, Offset(0f, h * 0.25f), Offset(w, h * 0.25f), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, h * 0.75f), Offset(w, h * 0.75f), strokeWidth = 1f)
                    drawLine(zeroLineColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.5f)

                    // Vertical log frequency markers (100 Hz, 1 kHz, 10 kHz)
                    for (freq in floatArrayOf(100f, 1000f, 10000f)) {
                        val x = ((ln(freq / 20.0) / ln(1000.0)).toFloat()) * w
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    }

                    EqualizerDefaults.computeTotalCurveDb(
                        settings = settings,
                        sampleRate = EffectsLiveMeters.pipelineSampleRateHz.toDouble().coerceAtLeast(44100.0),
                        freqsHz = freqs,
                        outDb = outDb,
                        scratchCoeffs = scratch
                    )

                    curvePath.rewind()
                    fillPath.rewind()
                    for (i in 0 until sampleCount) {
                        val x = (i.toFloat() / (sampleCount - 1)) * w
                        val db = outDb[i].coerceIn(-15f, 15f)
                        val y = midY - (db / 15f) * (h * 0.44f)
                        if (i == 0) {
                            curvePath.moveTo(x, y)
                            fillPath.moveTo(x, midY)
                            fillPath.lineTo(x, y)
                        } else {
                            curvePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, midY)
                    fillPath.close()

                    drawPath(fillPath, brush = fillBrush)
                    drawPath(curvePath, color = curveColor, style = if (active) stroke else dashStroke)
                }
            }
    )
}

/**
 * Compact micro-wave indicator used inside Hub cards (pauses frame loop when inactive/locked).
 */
@Composable
fun HubMicroWave(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) {
            phase = 0f
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                phase = ((now - start) / 1_000_000_000f) * 3.2f
            }
        }
    }
    val path = remember { Path() }
    Box(
        modifier = modifier
            .drawWithCache {
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                onDrawBehind {
                    val w = size.width
                    val h = size.height
                    val midY = h * 0.5f
                    val amp = if (active) h * 0.34f else h * 0.08f
                    path.rewind()
                    val steps = 28
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = t * w
                        val env = sin(t * PI).toFloat()
                        val y = midY + sin(t * 10f - phase) * amp * env
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = color.copy(alpha = if (active) 0.9f else 0.35f), style = stroke)
                }
            }
    )
}

/** Deep Bass animated sub-harmonic wave visualizer (monotonic frameNanos). */
@Composable
fun SubBassWaveVisualizer(
    enabled: Boolean,
    level: Float,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) { phase = 0f; return@LaunchedEffect }
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> phase = ((now - start) / 1_000_000_000f) * 4.5f }
        }
    }
    val p1 = remember { Path() }
    val p2 = remember { Path() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .drawWithCache {
                val s1 = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                val s2 = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
                onDrawBehind {
                    val w = size.width; val h = size.height; val mid = h * 0.5f
                    val amp = if (enabled) (0.18f + level * 0.28f) * h else h * 0.04f
                    p1.rewind(); p2.rewind()
                    val n = 48
                    for (i in 0..n) {
                        val t = i.toFloat() / n
                        val x = t * w
                        val env = sin(t * PI).toFloat()
                        val y1 = mid + sin(t * 8f - phase) * amp * env
                        val y2 = mid + sin(t * 16f - phase * 1.4f) * (amp * 0.5f) * env
                        if (i == 0) { p1.moveTo(x, y1); p2.moveTo(x, y2) } else { p1.lineTo(x, y1); p2.lineTo(x, y2) }
                    }
                    drawPath(p2, secondary.copy(alpha = if (enabled) 0.55f else 0.15f), style = s2)
                    drawPath(p1, primary.copy(alpha = if (enabled) 0.95f else 0.25f), style = s1)
                }
            }
    )
}

/** Warm Audio gentle saturation transfer curve (`tanh`). */
@Composable
fun AnalogWarmthVisualizer(
    enabled: Boolean,
    level: Float,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val path = remember { Path() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .drawWithCache {
                val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
                onDrawBehind {
                    val w = size.width; val h = size.height
                    drawLine(grid, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1f)
                    drawLine(grid, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), 1f)
                    val drive = if (enabled) 1.0 + level * 1.6 else 1.0
                    val norm = tanh(drive)
                    path.rewind()
                    for (i in 0..40) {
                        val t = i.toFloat() / 40f
                        val xIn = (t * 2f - 1f).toDouble()
                        val yOut = if (enabled) tanh(xIn * drive) / norm else xIn
                        val px = t * w
                        val py = (h * 0.5f) - (yOut.toFloat() * h * 0.42f)
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(path, color.copy(alpha = if (enabled) 0.95f else 0.3f), style = stroke)
                }
            }
    )
}

/** Bright Audio / Clear Audio stylized shelf & presence curve. */
@Composable
fun AirPresenceCurveVisualizer(
    enabled: Boolean,
    level: Float,
    isVocalPresence: Boolean,
    modifier: Modifier = Modifier
) {
    val color = if (isVocalPresence) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val path = remember { Path() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .drawWithCache {
                val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
                onDrawBehind {
                    val w = size.width; val h = size.height; val mid = h * 0.62f
                    drawLine(grid, Offset(0f, mid), Offset(w, mid), 1f)
                    path.rewind()
                    for (i in 0..48) {
                        val t = i.toFloat() / 48f
                        val boost = if (!enabled) 0f else if (isVocalPresence) {
                            val dip = -0.35f * exp(-((t - 0.32f) * (t - 0.32f)) / 0.015f)
                            val peak = 0.85f * exp(-((t - 0.66f) * (t - 0.66f)) / 0.025f)
                            (dip + peak) * level
                        } else {
                            (1f / (1f + exp(-(t - 0.72f) * 14f))) * level
                        }
                        val py = mid - boost * (h * 0.48f)
                        if (i == 0) path.moveTo(t * w, py) else path.lineTo(t * w, py)
                    }
                    drawPath(path, color.copy(alpha = if (enabled) 0.95f else 0.3f), style = stroke)
                }
            }
    )
}

/** Headphone Optimization / Meier-Bauer binaural crossfeed arcs. */
@Composable
fun BinauralCrossfeedVisualizer(
    enabled: Boolean,
    preset: CrossfeedPreset,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val outline = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .drawWithCache {
                val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
                val dash = Stroke(1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f))
                onDrawBehind {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.52f
                    val headR = size.height * 0.28f
                    drawCircle(outline, radius = headR, center = Offset(cx, cy), style = stroke)
                    val spread = when (preset) {
                        CrossfeedPreset.SUBTLE -> 0.56f
                        CrossfeedPreset.NATURAL -> 0.70f
                        CrossfeedPreset.WIDE -> 0.84f
                    }
                    val leftX = cx - size.width * 0.32f * spread
                    val rightX = cx + size.width * 0.32f * spread
                    drawCircle(if (enabled) primary else outline, 7.dp.toPx(), Offset(leftX, cy))
                    drawCircle(if (enabled) secondary else outline, 7.dp.toPx(), Offset(rightX, cy))
                    if (enabled) {
                        drawLine(primary.copy(alpha = 0.7f), Offset(leftX, cy), Offset(cx + headR * 0.8f, cy - 6.dp.toPx()), strokeWidth = 2.dp.toPx(), pathEffect = dash.pathEffect)
                        drawLine(secondary.copy(alpha = 0.7f), Offset(rightX, cy), Offset(cx - headR * 0.8f, cy + 6.dp.toPx()), strokeWidth = 2.dp.toPx(), pathEffect = dash.pathEffect)
                    }
                }
            }
    )
}

/** Dynamic Compressor transfer curve + low-overhead polled Gain Reduction meter. */
@Composable
fun CompressorCurveVisualizer(
    enabled: Boolean,
    thresholdDb: Float,
    ratio: Float,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    var grDb by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(enabled) {
        if (!enabled) { grDb = 0f; return@LaunchedEffect }
        while (true) {
            grDb = EffectsLiveMeters.gainReductionDb
            delay(80L)
        }
    }

    val path = remember { Path() }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .drawWithCache {
                    val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
                    val refStroke = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f))
                    onDrawBehind {
                        val w = size.width; val h = size.height
                        drawLine(grid, Offset(0f, h), Offset(w, 0f), strokeWidth = 1.5f, pathEffect = refStroke.pathEffect)
                        path.rewind()
                        val minDb = -48f
                        for (i in 0..48) {
                            val inDb = minDb + (i / 48f) * (0f - minDb)
                            val over = inDb - thresholdDb
                            val outDb = if (enabled && over > 0f) thresholdDb + over / ratio.coerceAtLeast(1f) else inDb
                            val px = ((inDb - minDb) / -minDb) * w
                            val py = h - ((outDb - minDb) / -minDb) * h
                            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        drawPath(path, if (enabled) primary else grid, style = stroke)
                    }
                }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "GR",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = { (grDb / 18f).coerceIn(0f, 1f) },
                modifier = Modifier.weight(1f).height(6.dp),
                color = tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Text(
                text = String.format(Locale.US, "-%.1f dB", grDb),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (grDb > 0.2f) tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Smart Volume AGC live gain indicator (polled cleanly at ~10 Hz). */
@Composable
fun SmartVolumeAgcMeter(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var agcDb by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) { agcDb = 0f; return@LaunchedEffect }
        while (true) {
            agcDb = EffectsLiveMeters.smartVolumeGainDb
            delay(120L)
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Live Auto-Gain",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (!enabled) "Inactive" else String.format(Locale.US, "%+.1f dB", agcDb),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
