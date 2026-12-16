package com.shashwat.liquidass.effects

import androidx.annotation.FloatRange
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import com.shashwat.liquidass.BackdropEffectScope
import com.shashwat.liquidass.BackdropEffectScopeImpl
import com.shashwat.liquidass.isRenderEffectSupported

fun BackdropEffectScope.blur(
    @FloatRange(from = 0.0) radius: Float,
    edgeTreatment: TileMode = TileMode.Clamp
) {
    if (!isRenderEffectSupported()) return
    if (!radius.isFinite() || radius <= 0f) return

    if (edgeTreatment != TileMode.Clamp || renderEffect != null) {
        if (radius > padding) {
            padding = radius
        }
    }

    val effectiveRadius = BlurEffectCache.quantize(radius)
    val input = renderEffect
    renderEffect = if (this is BackdropEffectScopeImpl) {
        val cache = (lastBlur as? LastBlur) ?: LastBlur().also { lastBlur = it }
        cache.get(input, effectiveRadius, edgeTreatment)
    } else {
        BlurEffectCache.get(input, effectiveRadius, edgeTreatment)
    }
}

/** Keep a single entry per attached node, including when the radius is animated. */
private class LastBlur {
    private var input: RenderEffect? = null
    private var radius = Float.NaN
    private var tileMode = TileMode.Clamp
    private var effect: RenderEffect? = null

    fun get(input: RenderEffect?, radius: Float, tileMode: TileMode): RenderEffect? {
        val previous = effect
        if (previous != null && this.input === input && this.radius == radius && this.tileMode == tileMode) {
            return previous
        }
        val updated = BlurEffectCache.get(input, radius, tileMode)
        this.input = input
        this.radius = radius
        this.tileMode = tileMode
        effect = updated
        return updated
    }
}
