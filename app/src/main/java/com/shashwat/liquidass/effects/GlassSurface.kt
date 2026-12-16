package com.shashwat.liquidass.effects

import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.util.fastCoerceAtLeast
import com.shashwat.liquidass.BackdropEffectScope
import com.shashwat.liquidass.internal.GlassSurfaceShaderString
import com.shashwat.liquidass.internal.RuntimeShaderEffect
import com.shashwat.liquidass.isRuntimeShaderSupported

/**
 * The whole glass face in one runtime-shader pass: inner lens ray, outer rim ray, max-luma knee and
 * the face colour matrix (see [GlassSurfaceShaderString]).
 *
 * Replaces `colorFilter(matrix)` + `lens(...)`: one pass instead of two. Put it after `blur(...)`;
 * the matrix is affine and the blur's weights sum to one, so applying it after the blur gives the
 * same face as applying it before.
 *
 * Where runtime shaders are missing (API < 33) it falls back to the plain colour matrix, exactly the
 * old look without refraction.
 */
fun BackdropEffectScope.glassSurface(
    faceMatrix: ColorMatrix,
    refractionHeight: Float,
    refractionAmount: Float,
    rimWidth: Float,
    rimAmount: Float,
    rimMix: Float,
    lumaMax: Float,
    /** Glasmio luminanceRollOff (dark glass: .4 controls, .65 panels; 0 = off). */
    rollOff: Float = 0f,
    depthEffect: Boolean = false,
) {
    val radii = surfaceCornerRadii()
    if (!isRuntimeShaderSupported() || radii == null || refractionHeight <= 0f) {
        colorFilter(androidx.compose.ui.graphics.ColorFilter.colorMatrix(faceMatrix))
        return
    }
    if (padding > 0f) {
        padding = (padding - refractionHeight).fastCoerceAtLeast(0f)
    }
    val shader = obtainRuntimeShader("GlassSurface", GlassSurfaceShaderString)
    val (m, o) = toShaderMatrix(faceMatrix)
    shader.apply {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("offset", -padding, -padding)
        setFloatUniform("cornerRadii", radii)
        setFloatUniform("refractionHeight", refractionHeight)
        setFloatUniform("refractionAmount", -refractionAmount.fastCoerceAtLeast(0f))
        setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
        setFloatUniform("rimWidth", rimWidth.fastCoerceAtLeast(0.0001f))
        setFloatUniform("rimAmount", rimAmount.fastCoerceAtLeast(0f))
        setFloatUniform("rimMix", rimMix.coerceIn(0f, 1f))
        setFloatUniform("lumaMax", lumaMax.coerceIn(0f, 2f))
        setFloatUniform("rollOff", rollOff.coerceIn(0f, 1f))
        setFloatUniform("faceMatrix", m)
        setFloatUniform("faceOffset", o[0], o[1], o[2], o[3])
    }
    effect(RuntimeShaderEffect(shader, "content"))
}

/**
 * Android's 4x5 colour matrix (row-major, offsets in 0..255) as an AGSL float4x4 (column-major)
 * plus a float4 offset in 0..1.
 */
internal fun toShaderMatrix(matrix: ColorMatrix): Pair<FloatArray, FloatArray> =
    GlassSurfaceMath.toShaderMatrix(matrix.values)

internal fun BackdropEffectScope.surfaceCornerRadii(): FloatArray? = when (val s = shape) {
    is com.kyant.shapes.RoundedRectangularShape -> {
        val k = contentScale
        val c = s.corners(size / k, layoutDirection, this)
        floatArrayOf(c.topLeft * k, c.topRight * k, c.bottomRight * k, c.bottomLeft * k)
    }
    is androidx.compose.foundation.shape.AbsoluteRoundedCornerShape -> {
        val k = contentScale
        val full = size / k
        val max = full.minDimension / 2f
        floatArrayOf(
            s.topStart.toPx(full, this).coerceAtMost(max) * k,
            s.topEnd.toPx(full, this).coerceAtMost(max) * k,
            s.bottomEnd.toPx(full, this).coerceAtMost(max) * k,
            s.bottomStart.toPx(full, this).coerceAtMost(max) * k,
        )
    }
    is androidx.compose.foundation.shape.CornerBasedShape -> {
        val k = contentScale
        val full = size / k
        val max = full.minDimension / 2f
        val ltr = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr
        val tl = (if (ltr) s.topStart else s.topEnd).toPx(full, this).coerceAtMost(max)
        val tr = (if (ltr) s.topEnd else s.topStart).toPx(full, this).coerceAtMost(max)
        val br = (if (ltr) s.bottomEnd else s.bottomStart).toPx(full, this).coerceAtMost(max)
        val bl = (if (ltr) s.bottomStart else s.bottomEnd).toPx(full, this).coerceAtMost(max)
        floatArrayOf(tl * k, tr * k, br * k, bl * k)
    }
    else -> {
        val k = contentScale
        val full = size / k
        val max = full.minDimension / 2f
        when (val outline = s.createOutline(full, layoutDirection, this)) {
            is androidx.compose.ui.graphics.Outline.Rounded -> floatArrayOf(
                outline.roundRect.topLeftCornerRadius.x.coerceAtMost(max) * k,
                outline.roundRect.topRightCornerRadius.x.coerceAtMost(max) * k,
                outline.roundRect.bottomRightCornerRadius.x.coerceAtMost(max) * k,
                outline.roundRect.bottomLeftCornerRadius.x.coerceAtMost(max) * k,
            )
            is androidx.compose.ui.graphics.Outline.Rectangle -> FloatArray(4)
            is androidx.compose.ui.graphics.Outline.Generic -> FloatArray(4) { max * k }
        }
    }
}
