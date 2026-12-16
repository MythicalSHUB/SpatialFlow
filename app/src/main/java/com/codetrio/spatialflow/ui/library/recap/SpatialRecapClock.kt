package com.codetrio.spatialflow.ui.library.recap

import android.util.SparseArray
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

private val CornerShapeCache = SparseArray<RoundedCornerShape>()

/**
 * Cached corner shapes in half-pixel steps so morphing corners allocate nothing per frame.
 */
internal fun cachedRecapCornerShape(radiusPx: Float): RoundedCornerShape {
    val key = (radiusPx.coerceAtLeast(0f) * 2f).roundToInt()
    return CornerShapeCache.get(key)
        ?: RoundedCornerShape(key / 2f).also { CornerShapeCache.put(key, it) }
}

internal val SpatialSmoothEasing: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
internal val SpatialMorphEasing: Easing = CubicBezierEasing(0.42f, 0.0f, 0.18f, 1.0f)

internal fun seg(t: Float, start: Float, end: Float): Float {
    if (end <= start) return if (t >= end) 1f else 0f
    return ((t - start) / (end - start)).coerceIn(0f, 1f)
}

internal fun smoothSeg(t: Float, start: Float, end: Float): Float =
    SpatialSmoothEasing.transform(seg(t, start, end))

internal object SpatialRecapClock {
    private val epoch = System.nanoTime()
    fun seconds(frameNanos: Long): Double = (frameNanos - epoch) / 1_000_000_000.0
}

/**
 * Single draw-phase clock. Read [frameNanos], [seconds], or [sway] ONLY inside
 * `drawWithCache` / `onDrawBehind` / `graphicsLayer` lambdas to maintain 0 recompositions.
 */
@Stable
internal class RecapTime {
    var frameNanos by mutableLongStateOf(System.nanoTime())
    val seconds: Double get() = SpatialRecapClock.seconds(frameNanos)
    val sway: Float get() = (seconds % 3600.0).toFloat()
}

@Composable
internal fun rememberRecapTime(
    running: Boolean = true,
    held: () -> Boolean = { false }
): RecapTime {
    val time = remember { RecapTime() }
    val isHeld by rememberUpdatedState(held)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            if (isHeld()) snapshotFlow { isHeld() }.first { !it }
            withInfiniteAnimationFrameNanos { time.frameNanos = it }
        }
    }
    return time
}

/**
 * The 5 SpatialFlow Recap story chapters inspired by the collectible pop-editorial reference.
 */
internal enum class SpatialRecapChapter(
    val durationSec: Float,
    val beats: FloatArray
) {
    LISTENING_TIME(5.5f, floatArrayOf(0.45f)),
    TOP_ARTIST(6.5f, floatArrayOf(0.42f)),
    TOP_ARTISTS_RANKED(7.0f, floatArrayOf(0.35f)),
    TOP_TRACKS_RANKED(7.0f, floatArrayOf(0.35f)),
    SUMMARY_SHEET(18.0f, FloatArray(0))
}

/**
 * Controls chapter progression, beat-stepping on tap, hold-to-pause, and smooth
 * cross-chapter transitions without triggering composable-tree recompositions on every tick.
 */
@Stable
internal class RecapTimeline(
    val chapters: List<SpatialRecapChapter> = SpatialRecapChapter.entries
) {
    var currentIndex by mutableIntStateOf(0)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var isHeld by mutableStateOf(false)
    var fluidSeconds by mutableFloatStateOf(0f)
        private set

    var outgoingChapter by mutableStateOf<SpatialRecapChapter?>(null)
        private set
    var outgoingProgress by mutableFloatStateOf(0f)
        private set
    val transitionAnim = Animatable(1f)
    val isTransitioning: Boolean get() = outgoingChapter != null && transitionAnim.value < 0.999f

    val currentChapter: SpatialRecapChapter
        get() = chapters[currentIndex.coerceIn(0, chapters.lastIndex)]

    fun tick(dtSec: Float) {
        if (isHeld) return
        val clampedDt = dtSec.coerceIn(0f, 0.08f)
        fluidSeconds += clampedDt
        if (currentIndex == chapters.lastIndex && progress >= 0.999f) {
            progress = 1f
            return
        }
        val next = progress + (clampedDt / currentChapter.durationSec)
        if (next >= 1f) {
            if (currentIndex < chapters.lastIndex) {
                advanceTo(currentIndex + 1)
            } else {
                progress = 1f
            }
        } else {
            progress = next
        }
    }

    fun stepForward(): Boolean {
        val nextBeat = currentChapter.beats.firstOrNull { it > progress + 0.04f }
        if (nextBeat != null) {
            progress = nextBeat
            return true
        }
        if (currentIndex < chapters.lastIndex) {
            advanceTo(currentIndex + 1)
            return true
        }
        return false
    }

    fun stepBackward(): Boolean {
        if (progress > 0.25f && currentIndex > 0) {
            progress = 0f
            return true
        }
        if (currentIndex > 0) {
            advanceTo(currentIndex - 1)
            return true
        }
        progress = 0f
        return false
    }

    fun jumpTo(chapter: SpatialRecapChapter) {
        val idx = chapters.indexOf(chapter)
        if (idx >= 0 && idx != currentIndex) {
            advanceTo(idx)
        }
    }

    private fun advanceTo(targetIndex: Int) {
        outgoingChapter = currentChapter
        outgoingProgress = progress
        currentIndex = targetIndex.coerceIn(0, chapters.lastIndex)
        progress = 0f
    }
}
