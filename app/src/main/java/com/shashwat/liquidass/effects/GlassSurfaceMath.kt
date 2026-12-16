package com.shashwat.liquidass.effects

/**
 * Pure maths behind [glassSurface] (no Android types), so it can be unit-tested off-device.
 * Mirrors the AGSL in `GlassSurfaceShaderString` line for line.
 */
object GlassSurfaceMath {
    /**
     * Android's 4x5 colour matrix (20 floats, row-major, offsets in 0..255) as a column-major 4x4
     * plus a 0..1 offset, the layout AGSL's `float4x4` uniform expects.
     */
    fun toShaderMatrix(values: FloatArray): Pair<FloatArray, FloatArray> {
        require(values.size == 20) { "colour matrix needs 20 values" }
        val m = FloatArray(16)
        for (row in 0 until 4) for (col in 0 until 4) m[col * 4 + row] = values[row * 5 + col]
        val o = FloatArray(4) { row -> values[row * 5 + 4] / 255f }
        return m to o
    }

    /** What Android's ColorMatrixColorFilter does to one un-premultiplied colour (0..1). */
    fun applyColorMatrix(values: FloatArray, rgba: FloatArray): FloatArray = FloatArray(4) { row ->
        var v = values[row * 5 + 4] / 255f
        for (col in 0 until 4) v += values[row * 5 + col] * rgba[col]
        v.coerceIn(0f, 1f)
    }

    /** The shader's face(): max-luma knee, then the column-major matrix + offset. */
    fun shaderFace(m: FloatArray, o: FloatArray, lumaMax: Float, rgba: FloatArray): FloatArray {
        val u = rgba.copyOf()
        val l = 0.213f * u[0] + 0.715f * u[1] + 0.072f * u[2]
        if (l > lumaMax && l > 0f) {
            val target = lumaMax + (l - lumaMax) * 0.25f
            for (i in 0 until 3) u[i] *= target / l
        }
        return FloatArray(4) { row ->
            var v = o[row]
            for (col in 0 until 4) v += m[col * 4 + row] * u[col]
            v.coerceIn(0f, 1f)
        }
    }

    /** The lens' circular displacement profile (same as the existing lens shader). */
    fun circleMap(x: Float): Float = 1f - kotlin.math.sqrt(1f - x * x)

    /**
     * The shader's keepInside() on one axis: a read at [p] folded back inside a layer [bound] px
     * long (mirrored at both edges, then kept half a pixel in). Reads past the layer used to return
     * transparent and leave the rim part see-through.
     */
    fun keepInside(p: Float, bound: Float): Float {
        var v = kotlin.math.abs(p)
        v = bound - kotlin.math.abs(bound - v)
        return v.coerceIn(0.5f, bound - 0.5f)
    }

    /** The shader's radiusAt() on the centred coordinate: corner radii are (tl, tr, br, bl). */
    fun radiusAt(x: Float, y: Float, radii: FloatArray): Float = when {
        x >= 0f -> if (y <= 0f) radii[1] else radii[2]
        else -> if (y <= 0f) radii[0] else radii[3]
    }

    /**
     * Texture reads the shader makes at a pixel [inset] px inside the edge: 1 in the middle and the
     * refraction band, 2 only inside the rim band. The old colorFilter + lens chain read 1 per pixel
     * per pass, i.e. 2 reads over 2 passes everywhere.
     */
    fun tapsAt(inset: Float, refractionHeight: Float, rimWidth: Float, rimMix: Float): Int = when {
        inset >= refractionHeight -> 1
        rimMix > 0f && inset < rimWidth -> 2
        else -> 1
    }

    /** Weight of the outer ray at [inset] px inside the edge (0 outside the rim band). */
    fun rimWeight(inset: Float, rimWidth: Float, rimMix: Float): Float =
        if (rimMix <= 0f || inset >= rimWidth) 0f else rimMix * (1f - inset / rimWidth)

    // ---- iOS 27 measured model (MeasuredGlassShaderString / measuredGlass) ----

    /** Resting bevel map: depth u (0 = edge, 1 = W inside) -> depth the backdrop is sampled from. */
    fun restMap(u: Float): Float = when {
        u < 0.14f -> 0.55f + 0.10f * (0.14f - u) / 0.14f
        u < 0.38f -> 0.55f
        u < 0.76f -> 0.55f + (0.76f - 0.55f) * ((u - 0.38f) / 0.38f)
        else -> u
    }

    /**
     * Source depth (in units of W) the shader samples at depth [u]: the rest map on corner arcs
     * ([arc] = 1, the whole capsule), a near-identity +0.06 W on straight runs ([arc] = 0).
     */
    fun restSource(u: Float, arc: Float): Float {
        val straight = kotlin.math.min(u + 0.06f, kotlin.math.max(u, 0.76f))
        return straight + (restMap(u) - straight) * arc
    }

    /**
     * The shader's tone + chroma on one un-premultiplied colour (no luma knee): luma blended toward
     * the tint, lifted and bowed; colour kept around it with gains g0 + g1 * y. Result clamped 0..1.
     */
    fun tone(
        x: FloatArray,
        tintAlpha: Float,
        tintLuma: Float,
        lift: Float,
        bow: Float,
        g0: FloatArray,
        g1: FloatArray,
    ): FloatArray {
        val y = 0.2126f * x[0] + 0.7152f * x[1] + 0.0722f * x[2]
        val toneY = (1f - tintAlpha) * y + tintAlpha * tintLuma + lift + bow * y * (1f - y)
        return FloatArray(3) { i -> (toneY + (g0[i] + g1[i] * y) * (x[i] - y)).coerceIn(0f, 1f) }
    }

    /** Additive rim light at [dDp] dp inside the edge for an outward normal with y component [ny]. */
    fun rimBead(dDp: Float, ny: Float): Float {
        if (dDp > 4f) return 0f
        val e = (dDp - 0.33f) / 0.45f
        val bead = kotlin.math.exp(-(e * e)) + 0.08f * kotlin.math.exp(-kotlin.math.max(dDp - 0.6f, 0f) / 1.33f)
        val a = kotlin.math.abs(ny)
        val lobe = (a * a) * (a * a) * (a * a) * (a * a)
        return bead * lobe
    }

    /** Kernels of the measured material: wide tone blur B, detail blur D and D's share k. */
    data class MeasuredKernels(val wideSigmaDp: Float, val detailSigmaDp: Float, val detailShare: Float)

    const val DetailSigmaDp = 0.33f
    const val DetailSigmaMaxDp = 4f
    const val DetailShare = 0.275f
    const val BlurWideExtraDp = 12f
    const val BlurDetailFade = 0.5f

    /**
     * Settings › Blur ([blur] 0..1) on the measured material. What shows through the glass is the
     * detail term, so the slider softens D (0.33 -> 4 dp on a geometric curve, so every step reads as
     * the same amount softer instead of text vanishing by 50 %), fades its share and widens B.
     * blur = 0 is the iOS 27 calibration.
     */
    fun measuredKernels(
        baseWideSigmaDp: Float,
        frostScale: Float,
        blur: Float,
        intensity: Float,
        detailEnabled: Boolean,
    ): MeasuredKernels {
        val b = blur.coerceIn(0f, 1f)
        val i = intensity.coerceIn(0f, 1f)
        val wide = baseWideSigmaDp * frostScale + BlurWideExtraDp * b
        val detail = DetailSigmaDp * kotlin.math.exp(kotlin.math.ln(DetailSigmaMaxDp / DetailSigmaDp) * b)
        val share = if (!detailEnabled) 0f else DetailShare * (1f - i) * (1f - BlurDetailFade * b)
        return MeasuredKernels(wide, detail, share)
    }

    /** Contrast of a sine pattern of period [periodDp] kept by the two-Gaussian mix (its MTF). */
    fun keptContrast(k: MeasuredKernels, periodDp: Float): Float {
        val c = 2.0 * kotlin.math.PI * kotlin.math.PI / (periodDp.toDouble() * periodDp)
        val d = kotlin.math.exp(-c * k.detailSigmaDp * k.detailSigmaDp)
        val w = kotlin.math.exp(-c * k.wideSigmaDp * k.wideSigmaDp)
        return (k.detailShare * d + (1f - k.detailShare) * w).toFloat()
    }

    /** Gaussian sigma -> the 'radius' Android's blur RenderEffect takes (inverse of Skia's 0.57735 r + 0.5). */
    fun sigmaToRadius(sigma: Float): Float = kotlin.math.max(0f, (sigma - 0.5f) / 0.57735f)
}
