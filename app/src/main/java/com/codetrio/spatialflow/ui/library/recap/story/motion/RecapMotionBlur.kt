package com.codetrio.spatialflow.ui.library.recap.story.motion

import android.graphics.Shader
import android.os.Build
import android.util.SparseArray
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import kotlin.math.roundToInt

/** Runtime switch honoring system reduced-motion (`ANIMATOR_DURATION_SCALE == 0`). */
object RecapMotionBlurConfig {
    @Volatile
    var enabled: Boolean = true
}

internal const val MIN_BLUR_RADIUS_PX = 2.0f
internal const val MAX_BLUR_RADIUS_PX = 20.0f
internal const val BLUR_BUCKET_PX = 2

/**
 * Quantizes [radius] into 2 px buckets strictly within `[2, 20]` (returns `0` to skip blur).
 * Caps native `RenderEffect` allocations at 10 per axis instead of 56.
 */
internal fun blurBucketKey(radius: Float): Int {
    if (radius < MIN_BLUR_RADIUS_PX) return 0
    val clamped = radius.coerceAtMost(MAX_BLUR_RADIUS_PX)
    return (clamped / BLUR_BUCKET_PX).roundToInt().coerceAtLeast(1) * BLUR_BUCKET_PX
}

private val BlurXCache = SparseArray<RenderEffect>()
private val BlurYCache = SparseArray<RenderEffect>()
private val BlurIsoCache = SparseArray<RenderEffect>()

private fun cachedDirectionalBlur(
    cache: SparseArray<RenderEffect>,
    radius: Float,
    axis: Int // 0 = X, 1 = Y, 2 = isotropic
): RenderEffect? {
    if (!RecapMotionBlurConfig.enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val key = blurBucketKey(radius)
    if (key == 0) return null
    cache.get(key)?.let { return it }

    val primary = key.toFloat()
    val secondary = (primary * 0.24f).coerceAtLeast(0.5f)
    val rx = when (axis) {
        0 -> primary
        1 -> secondary
        else -> primary
    }
    val ry = when (axis) {
        0 -> secondary
        1 -> primary
        else -> primary
    }
    val effect = android.graphics.RenderEffect
        .createBlurEffect(rx, ry, Shader.TileMode.DECAL)
        .asComposeRenderEffect()
    cache.put(key, effect)
    return effect
}

fun GraphicsLayerScope.motionBlurX(radius: Float) {
    renderEffect = cachedDirectionalBlur(BlurXCache, radius, axis = 0)
}

fun GraphicsLayerScope.motionBlurY(radius: Float) {
    renderEffect = cachedDirectionalBlur(BlurYCache, radius, axis = 1)
}

fun GraphicsLayerScope.motionBlur(radius: Float) {
    renderEffect = cachedDirectionalBlur(BlurIsoCache, radius, axis = 2)
}

/**
 * Blurs along whichever axis is moving fastest right now (horizontal, vertical, or isotropic).
 */
fun GraphicsLayerScope.blurAlong(sideways: Float, upDown: Float, both: Float = 0f) {
    when {
        both >= sideways && both >= upDown -> motionBlur(both)
        sideways >= upDown -> motionBlurX(sideways)
        else -> motionBlurY(upDown)
    }
}
