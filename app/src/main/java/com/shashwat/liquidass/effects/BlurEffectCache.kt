package com.shashwat.liquidass.effects

import android.os.Build
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Shared quantized Compose [BlurEffect] cache.
 *
 * Clamps radii to 54px on Android 12-14 (API 31-34) to avoid Skia multi-pass FBO stalls,
 * and quantizes radii so dynamic inputs don't thrash native SkImageFilter allocations.
 */
internal object BlurEffectCache {
    private val cache = ConcurrentHashMap<Long, RenderEffect>()

    fun effectiveRadius(radius: Float): Float =
        if (Build.VERSION.SDK_INT <= 34) radius.coerceAtMost(54f) else radius

    fun quantize(radius: Float): Float {
        val clamped = effectiveRadius(radius)
        val quant = when {
            clamped <= 16f -> 0.5f
            clamped <= 32f -> 1.0f
            clamped <= 64f -> 2.0f
            else -> 4.0f
        }
        return (clamped / quant).roundToInt().coerceAtLeast(1) * quant
    }

    fun get(
        input: RenderEffect?,
        radius: Float,
        tileMode: TileMode = TileMode.Clamp
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !radius.isFinite() || radius <= 0.5f) {
            return input
        }
        val r = quantize(radius)
        if (input != null) {
            return BlurEffect(input, r, r, tileMode)
        }
        val modeBits = when (tileMode) {
            TileMode.Clamp -> 0L
            TileMode.Repeated -> 1L
            TileMode.Mirror -> 2L
            TileMode.Decal -> 3L
            else -> 4L
        }
        val key = (r.toRawBits().toLong() shl 4) or modeBits
        return cache.getOrPut(key) {
            BlurEffect(null, r, r, tileMode)
        }
    }
}
