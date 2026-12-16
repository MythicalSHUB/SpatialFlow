package com.shashwat.liquidass.effects

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.ui.graphics.asComposeRenderEffect
import com.shashwat.liquidass.BackdropEffectScope
import com.shashwat.liquidass.internal.MeasuredGlassShaderString
import com.shashwat.liquidass.internal.RuntimeShaderEffect
import com.shashwat.liquidass.internal.chain
import com.shashwat.liquidass.isRuntimeShaderSupported
import kotlin.math.max
import kotlin.math.min

/**
 * Calibration of the measured iOS 27 Liquid Glass model.
 *
 * Source: shayann07/liquidglass, docs/research/measured-model.md (Apache-2.0), fitted to pixel
 * captures of iOS 27. Tone values are the "Tint 50" (default) fit; [tintAmount] in [measuredGlass]
 * moves them toward the "Tinted" fit.
 */
object MeasuredGlassConstants {
    /** Detail share k in lin = B + k (D - B). */
    const val DetailShare = GlassSurfaceMath.DetailShare
    /** Sigma of the detail kernel D, dp. */
    const val DetailSigmaDp = GlassSurfaceMath.DetailSigmaDp
    /** Detail sigma at Settings › Blur = 100 %, dp (geometric from DetailSigmaDp). */
    const val DetailSigmaMaxDp = GlassSurfaceMath.DetailSigmaMaxDp
    /** Wide sigma added at Blur = 100 %, dp. */
    const val BlurWideExtraDp = GlassSurfaceMath.BlurWideExtraDp
    /** Fraction of the detail share removed at Blur = 100 %. */
    const val BlurDetailFade = GlassSurfaceMath.BlurDetailFade
    /** Wide kernel sigma, dp (controls / panels; menus use [WideSigmaMenuDp]). */
    const val WideSigmaDp = 15.5f
    const val WideSigmaMenuDp = 18f
    /** Additive rim bead peak (60 / 255). */
    const val RimPeak = 60f / 255f

    // Dark: blend toward black.
    const val DarkTintAlpha = 0.3985f
    const val DarkTintAlphaTinted = 0.737f
    const val DarkLift = 31.72f / 255f
    const val DarkBow = 101.01f / 255f
    val DarkGain0 = floatArrayOf(1.317f, 1.256f, 1.314f)
    val DarkGain1 = floatArrayOf(-0.427f, -0.351f, -0.429f)

    // Light: blend toward white.
    const val LightTintAlpha = 0.498f
    const val LightTintAlphaTinted = 0.733f
    const val LightLift = 5.5f / 255f
    const val LightBow = 0f
    val LightGain0 = floatArrayOf(0.988f, 0.952f, 0.979f)
    val LightGain1 = floatArrayOf(-0.076f, 0.028f, -0.045f)
}

/** Set once the measured shader failed to build on this device: every surface then uses the old path. */
@Volatile
internal var measuredGlassBroken: Boolean = false

/** Whether [measuredGlass] can run here (API 33+ and its shader has not failed to compile). */
fun measuredGlassAvailable(): Boolean = isRuntimeShaderSupported() && !measuredGlassBroken

/**
 * iOS 27 measured Liquid Glass (see [MeasuredGlassShaderString]): one normal blur pass
 * ([blurRadius], a plain RenderEffect blur), then the inward bevel lens, tone, chroma and rim bead in
 * one shader pass. No multi-kernel / multi-pass blur.
 *
 * Returns false (and leaves [BackdropEffectScope.renderEffect] / padding untouched) when it can't run,
 * so the caller falls back to the old path.
 *
 * @param blurRadius radius in px at full resolution of the single blur (Android blur radius)
 * @param tintAmount 0 = default glass, 1 = Tinted (Settings › Intensity)
 * @param bandScale scales the bevel band (0..2), @param lensStrength scales the lens shift (0..2)
 * @param dispersion colour split as a fraction of the band, @param rimPeak additive bead peak 0..1
 */
fun BackdropEffectScope.measuredGlass(
    isDark: Boolean,
    blurRadius: Float,
    tintAmount: Float,
    bandScale: Float,
    lensStrength: Float,
    dispersion: Float,
    rimPeak: Float,
    lumaMax: Float,
): Boolean {
    if (!isRuntimeShaderSupported() || measuredGlassBroken) return false
    val radii = surfaceCornerRadii() ?: return false

    val k = contentScale
    val radius = max(blurRadius, 0f) * k

    val shader = try {
        obtainRuntimeShader("MeasuredGlass", MeasuredGlassShaderString)
    } catch (e: Throwable) {
        measuredGlassBroken = true
        return false
    }

    val previousEffect = renderEffect
    val previousPadding = padding
    try {
        if (radius >= 0.5f) {
            // A single, normal blur pass.
            val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            renderEffect = renderEffect.chain(blur.asComposeRenderEffect())
            // The blur needs real content around the surface or its edges smear (capped so big
            // sheets stay affordable). Inward-only sampling needs no lens padding.
            padding = max(padding, min(radius, 64f * k))
        }

        val dark = isDark
        val t = tintAmount.coerceIn(0f, 1f)
        val tintAlpha = if (dark) mgLerp(MeasuredGlassConstants.DarkTintAlpha, MeasuredGlassConstants.DarkTintAlphaTinted, t)
        else mgLerp(MeasuredGlassConstants.LightTintAlpha, MeasuredGlassConstants.LightTintAlphaTinted, t)
        val tc = if (dark) 0f else 1f
        val lift = if (dark) MeasuredGlassConstants.DarkLift else MeasuredGlassConstants.LightLift
        val bow = (if (dark) MeasuredGlassConstants.DarkBow else MeasuredGlassConstants.LightBow) * (1f - t)
        val g0 = if (dark) MeasuredGlassConstants.DarkGain0 else MeasuredGlassConstants.LightGain0
        val g1 = if (dark) MeasuredGlassConstants.DarkGain1 else MeasuredGlassConstants.LightGain1
        // Tinted greys the colour out: gains move toward (1 - tintAlpha), slopes toward 0.
        val flat = 1f - tintAlpha
        val gain = FloatArray(3) { mgLerp(g0[it], flat, t) }
        val slope = FloatArray(3) { mgLerp(g1[it], 0f, t) }

        shader.apply {
            setFloatUniform("size", size.width, size.height)
            setFloatUniform("offset", -padding, -padding)
            setFloatUniform("cornerRadii", radii)
            setFloatUniform("bandScale", bandScale.coerceIn(0f, 2f))
            setFloatUniform("lensStrength", lensStrength.coerceIn(0f, 2f))
            setFloatUniform("dispersion", dispersion.coerceIn(0f, 0.2f))
            setFloatUniform("pxPerDp", max(density * k, 0.0001f))
            setFloatUniform("tintAlpha", tintAlpha)
            setFloatUniform("tintColor", tc, tc, tc)
            setFloatUniform("lift", lift)
            setFloatUniform("bow", bow)
            setFloatUniform("chromaGain", gain[0], gain[1], gain[2])
            setFloatUniform("chromaSlope", slope[0], slope[1], slope[2])
            setFloatUniform("rimPeak", rimPeak.coerceIn(0f, 1f))
            setFloatUniform("lumaMax", lumaMax.coerceIn(0f, 2f))
        }
        effect(RuntimeShaderEffect(shader, "content"))
        return true
    } catch (e: Throwable) {
        measuredGlassBroken = true
        renderEffect = previousEffect
        padding = previousPadding
        return false
    }
}

private fun mgLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
