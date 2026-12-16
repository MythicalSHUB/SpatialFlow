package com.shashwat.liquidass.effects

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import com.shashwat.liquidass.BackdropEffectScope
import com.shashwat.liquidass.internal.Ios27GlassShaderString
import com.shashwat.liquidass.internal.RuntimeShaderEffect
import com.shashwat.liquidass.isRuntimeShaderSupported
import kotlin.math.max
import kotlin.math.min

/**
 * Resolved material parameters for [ios27Glass], decoupled from any host theme.
 */
data class Ios27GlassLook(
    val materialFace: Boolean,
    val saturation: Float,
    val thickness: Float,
    val refractiveIndex: Float,
    val lightFromTop: Boolean,
    val rimLight: Float,
    val rimShade: Float,
    val rimShadeEnds: Float,
    val bodyShade: Float,
    val frostRadius: Float,
    val frostOpacity: Float,
    val frostClamp: Float,
    val blurWeight: Float,
    val edgeAbsorption: Float,
    val cleared: Float = 0f,
    val presence: Float = 1f,
)

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Applies the iOS 27 liquid-glass shader pass (`Ios27GlassShaderString`) with paraxial thin-prism
 * refraction, dual-layer weighted frost cloud, size-adaptive face tone mapping, VQ5 meniscus
 * edge absorption, dual-lobe rim light, and linear-burn hairline.
 */
fun BackdropEffectScope.ios27Glass(
    glassColor: Color,
    look: Ios27GlassLook,
    isDark: Boolean,
) {
    val radii = surfaceCornerRadii()
    if (!isRuntimeShaderSupported() || radii == null) {
        if (look.saturation != 1f) colorControls(saturation = look.saturation)
        return
    }
    val k = contentScale
    val shortestSideDp = (min(size.width, size.height) / k) / density
    val effectiveThicknessDp = if (look.thickness > 0f && shortestSideDp > 0f) {
        min(look.thickness, max(8f, shortestSideDp * 0.75f))
    } else look.thickness
    val thicknessPx = (effectiveThicknessDp.dp.toPx() * k).fastCoerceAtLeast(0f)
    if (padding > 0f) {
        padding = (padding - thicknessPx).fastCoerceAtLeast(0f)
    }

    val h = if (shortestSideDp > 0f) shortestSideDp.coerceIn(24f, 160f) else 44f
    val largeT = ((h - 64f) / 96f).coerceIn(0f, 1f)
    val darkCapT = ((h - 64f) / 40f).coerceIn(0f, 1f)
    val presence = look.presence.coerceIn(0f, 1f)
    val activeFace = look.materialFace && presence > 0.001f

    var faceBlack = 0f
    var faceWhite = 0f
    var faceMaxLuma = 1f
    var faceFillAlpha = 0f
    var faceChroma = 1f
    var bleedStrength = 0f
    val bleedSign = if (isDark) -1f else 1f
    if (activeFace) {
        if (isDark) {
            faceBlack = lerpF(0f, 0.125f, presence)
            faceWhite = lerpF(1f, 1.125f, presence)
            faceMaxLuma = lerpF(1f, lerpF(0.60f, 0.35f, darkCapT), presence)
            faceChroma = lerpF(1f, 1.30f, presence)
            bleedStrength = 0.80f * largeT * presence
        } else {
            faceBlack = lerpF(0f, 0.40f, presence)
            faceWhite = lerpF(1f, 1.03f, presence)
            faceMaxLuma = lerpF(1f, 0.94f, presence)
            faceFillAlpha = 0.20f * presence
            faceChroma = lerpF(1f, 1.20f, presence)
            bleedStrength = 0.50f * largeT * presence
        }
    }

    val effectiveFrostOpacity = if (look.frostOpacity > 0f) {
        lerpF(look.frostOpacity, 0.88f * (1f - look.cleared), largeT).coerceIn(0f, 1f)
    } else 0f
    val frostRadiusPx = (look.frostRadius.dp.toPx() * k).fastCoerceAtLeast(0f)

    val shader = obtainRuntimeShader("Ios27Glass", Ios27GlassShaderString)
    shader.apply {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("offset", -padding, -padding)
        setFloatUniform("cornerRadii", radii)
        setColorUniform("glassColor", glassColor)
        setFloatUniform("bodyMode", if (look.materialFace) 0f else 1f)
        setFloatUniform("saturation", look.saturation)
        setFloatUniform("thickness", thicknessPx)
        setFloatUniform("refractiveIndex", look.refractiveIndex)
        setFloatUniform("lightFromTop", if (look.lightFromTop) 1f else 0f)
        setFloatUniform("rimLight", look.rimLight)
        setFloatUniform("rimShade", look.rimShade)
        setFloatUniform("rimShadeEnds", look.rimShadeEnds)
        setFloatUniform("bodyShade", look.bodyShade)
        setFloatUniform("dprScale", (density / 3f) * k)
        setFloatUniform("frostRadius", frostRadiusPx)
        setFloatUniform("frostOpacity", effectiveFrostOpacity)
        setFloatUniform("frostClamp", look.frostClamp)
        setFloatUniform("blurWeight", look.blurWeight)
        setFloatUniform("edgeAbsorption", look.edgeAbsorption)
        setFloatUniform("uFace", faceBlack, faceWhite, faceMaxLuma, faceFillAlpha)
        setFloatUniform("uFaceExtra", faceChroma, bleedStrength, bleedSign, if (activeFace) 1f else 0f)
    }
    effect(RuntimeShaderEffect(shader, "content"))
}
