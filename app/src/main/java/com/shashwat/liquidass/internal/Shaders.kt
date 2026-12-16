package com.shashwat.liquidass.internal

import org.intellij.lang.annotations.Language

@Language("AGSL")
private const val RoundedRectSDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 clamped = max(cornerCoord, 0.0);
        float len = length(clamped);
        return len > 0.0001 ? sign(coord) * (clamped / len) : sign(coord) * float2(0.0, 1.0);
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}"""

@Language("AGSL")
private const val NativeGlassSdfAndOptics = """
float2 nativeGlassSafeNormal(float2 v) {
    return v / max(length(v), 0.000001);
}
float3 nativeGlassRoundedField(float2 point, float2 halfExtent, float2 radii, float normalMix) {
    if (min(abs(radii.x), abs(radii.y)) <= 0.000001) {
        float2 edge = abs(point) - halfExtent;
        float2 signs = float2(point.x < 0.0 ? -1.0 : 1.0, point.y < 0.0 ? -1.0 : 1.0);
        float2 normal = signs * (edge.x > edge.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
        float2 oval = nativeGlassSafeNormal(float2(point.x, point.y * halfExtent.x / max(halfExtent.y, 0.000001)));
        return float3(max(edge.x, edge.y), nativeGlassSafeNormal(mix(normal, oval, normalMix)));
    }
    float2 r = max(abs(radii), float2(0.001));
    float radius = min(r.x, r.y);
    float2 inverseAxis = radius / r;
    float2 local = point * inverseAxis;
    float2 extent = halfExtent * inverseAxis;
    float2 circle;
    float expandedRadius = radius * 1.5286649465560913;
    float2 curvature = clamp(2.8915570351735034 -
        1.4457785175867517 * (extent * 2.0) / expandedRadius, 0.0, 1.0);
    float baseRadius = mix(expandedRadius, radius, max(curvature.x, curvature.y));
    float2 edge = abs(local) - extent;
    circle = edge + baseRadius;
    float interior = min(max(circle.x, circle.y), 0.0);
    float2 z = max((edge + expandedRadius) / expandedRadius, 0.0);
    float largest = max(z.x, z.y);
    float t = largest > 0.0 ? clamp(min(z.x, z.y) / largest, 0.0, 1.0) : 0.0;
    float d = length(z);
    float polynomial = ((((-0.926054 * t + 3.15601) * t - 3.64122) * t +
        1.26803) * t + 0.268531) * t * t;
    float raw = d + 1.0 - 1.0 / (1.0 - polynomial * clamp(d, 0.0, 1.0));
    float alternate = 0.3458344340324402 +
        0.6541655659675598 * length(max(1.5286649465560913 * z - 0.528665, 0.0));
    float weight = clamp((z.y > z.x ? 1.0 : -1.0) * (t - 1.0) + 0.5, 0.0, 1.0);
    float corrected = mix(mix(raw, alternate, curvature.x), mix(raw, alternate, curvature.y), weight);
    float distance = interior + expandedRadius * float(half(corrected - 1.0));
    float2 positiveNormal = nativeGlassSafeNormal(max(circle, 0.0));
    if (positiveNormal.x + positiveNormal.y <= 0.0)
        positiveNormal = circle.x > circle.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
    float2 normal = positiveNormal * float2(local.x < 0.0 ? -1.0 : 1.0, local.y < 0.0 ? -1.0 : 1.0);
    float2 oval = nativeGlassSafeNormal(float2(local.x, local.y * extent.x / max(extent.y, 0.000001)));
    normal = nativeGlassSafeNormal(mix(normal, oval, normalMix));
    return float3(distance, normal * inverseAxis);
}
float nativeGlassDisplacement(float signedDistance, float inverseHeight, float signedAmount) {
    float u = clamp(-signedDistance * inverseHeight, 0.0, 1.0);
    return signedAmount * (1.0 - clamp(sqrt(u * (2.0 - u)), 0.0, 1.0));
}
float nativeGlassRefractionWeight(float signedDistance, float threshold0, float threshold1, float opacity) {
    float width = threshold1 - threshold0;
    float progress = width != 0.0 ? clamp((signedDistance - threshold0) / width, 0.0, 1.0)
        : step(threshold1, signedDistance);
    return opacity * progress;
}
"""

internal const val RoundedRectRefractionShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float saturation;

$RoundedRectSDF
$NativeGlassSdfAndOptics

half4 vibrant(half4 c) {
    if (saturation == 1.0 || c.a <= 0.0) return c;
    half3 rgb = c.rgb / c.a;
    half l = dot(rgb, half3(0.213, 0.715, 0.072));
    return half4(clamp(mix(half3(l), rgb, half(saturation)), 0.0, 1.0) * c.a, c.a);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float3 field = nativeGlassRoundedField(centeredCoord, halfSize, float2(radius), depthEffect * 0.5);
    float sd = field.x;
    if (sd > 0.0 || -sd >= refractionHeight) {
        return vibrant(content.eval(coord));
    }

    float d = nativeGlassDisplacement(sd, 1.0 / max(refractionHeight, 0.001), refractionAmount);
    float2 refractedCoord = coord + field.yz * d;
    return vibrant(content.eval(refractedCoord));
}"""

@Language("AGSL")
internal val RoundedRectRefractionWithDispersionShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float saturation;
uniform float chromaticAberration;

$RoundedRectSDF
$NativeGlassSdfAndOptics

half4 vibrant(half4 c) {
    if (saturation == 1.0 || c.a <= 0.0) return c;
    half3 rgb = c.rgb / c.a;
    half l = dot(rgb, half3(0.213, 0.715, 0.072));
    return half4(clamp(mix(half3(l), rgb, half(saturation)), 0.0, 1.0) * c.a, c.a);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float3 field = nativeGlassRoundedField(centeredCoord, halfSize, float2(radius), depthEffect * 0.5);
    float sd = field.x;
    if (sd > 0.0 || -sd >= refractionHeight) {
        return vibrant(content.eval(coord));
    }

    float d = nativeGlassDisplacement(sd, 1.0 / max(refractionHeight, 0.001), refractionAmount);
    float2 grad = field.yz;
    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;
    
    half4 color = half4(0.0);
    
    half4 red = vibrant(content.eval(refractedCoord + dispersedCoord));
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;
    
    half4 orange = vibrant(content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0)));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;
    
    half4 yellow = vibrant(content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0)));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;
    
    half4 green = vibrant(content.eval(refractedCoord));
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;
    
    half4 cyan = vibrant(content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0)));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;
    
    half4 blue = vibrant(content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0)));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;
    
    half4 purple = vibrant(content.eval(refractedCoord - dispersedCoord));
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;
    
    return color;
}"""

@Language("AGSL")
internal const val DefaultHighlightShaderString = """
uniform float2 size;
uniform float4 cornerRadii;
layout(color) uniform half4 color;
uniform float angle;
uniform float falloff;

$RoundedRectSDF

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 normal = float2(cos(angle), sin(angle));
    float d = dot(grad, normal);
    float intensity = pow(abs(d), falloff);
    return color * intensity;
}"""

@Language("AGSL")
internal const val AmbientHighlightShaderString = """
uniform float2 size;
uniform float4 cornerRadii;
uniform float angle;
uniform float falloff;

$RoundedRectSDF

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 normal = float2(cos(angle), sin(angle));
    float d = dot(grad, normal);
    float intensity = pow(abs(d), falloff);
    float t = step(0.0, d);
    return half4(t, t, t, 1.0) * intensity;
}"""

/**
 * Glasmio-style glass surface in ONE pass (runs right after the blur):
 *  1. inner ray: the lens' circular push inward over the refraction band (same as [RoundedRectRefractionShaderString]);
 *  2. outer rim ray: inside the thin rim band only, a second sample pushed outward is mixed in,
 *     which gives the bright lip at the edge;
 *  3. max luma: a soft knee that keeps bright backgrounds from glaring through the face;
 *  4. face matrix: the old ColorFilter pass (saturation + levels), now done here on the same sample.
 * Taps per pixel: 1 in the middle and the refraction band, 2 only inside the rim band. The colour
 * matrix used to be a separate pass before the blur; folding it in removes that pass.
 */
@Language("AGSL")
internal const val GlassSurfaceShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float rimWidth;
uniform float rimAmount;
uniform float rimMix;
uniform float lumaMax;
uniform float rollOff;
uniform float4x4 faceMatrix;
uniform float4 faceOffset;

$RoundedRectSDF
$NativeGlassSdfAndOptics

// The backdrop only exists inside this surface's own layer: a read past its edge returns nothing
// (transparent), which left the rim part-transparent, so the sharp, untinted page showed through
// as a ragged light/dark outline that changed with whatever was behind. Every read is folded back
// inside (mirrored at the edge, so no smeared edge pixel) and kept half a pixel in.
float2 keepInside(float2 p, float2 bounds) {
    p = abs(p);
    p = bounds - abs(bounds - p);
    return clamp(p, float2(0.5), bounds - float2(0.5));
}

half4 face(half4 c) {
    if (c.a <= 0.0) return c;
    float4 u = float4(float3(c.rgb) / float(c.a), float(c.a));
    float l = dot(u.rgb, float3(0.213, 0.715, 0.072));
    if (l > lumaMax) {
        // Soft knee: above the cap, brightness keeps rising at a quarter of the rate.
        float target = lumaMax + (l - lumaMax) * 0.25;
        u.rgb *= target / l;
    }
    if (rollOff > 0.0) {
        // Glasmio / QuartzCore luminance roll-off: attenuate luma, compensate chroma.
        float y = dot(u.rgb, float3(.2126, .7152, .0722));
        float gain = clamp(1.0 - y * rollOff, 0.0, 1.0);
        u.rgb = mix(float3(y * gain), u.rgb * gain, 1.0 + .3 * (1.0 - gain));
    }
    float4 m = faceMatrix * u + faceOffset;
    m = clamp(m, 0.0, 1.0);
    return half4(half3(m.rgb) * half(m.a), half(m.a));
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    // The content layer spans the surface plus its padding on each side (offset = -padding).
    float2 bounds = size - 2.0 * offset;

    float3 field = nativeGlassRoundedField(centeredCoord, halfSize, float2(radius), depthEffect * 0.5);
    float sd = field.x;
    if (sd > 0.0 || -sd >= max(refractionHeight, rimWidth)) {
        return face(content.eval(coord));
    }

    float d = nativeGlassDisplacement(sd, 1.0 / max(refractionHeight, 0.001), refractionAmount);
    float2 grad = field.yz;

    half4 c = content.eval(keepInside(coord + d * grad, bounds));
    if (rimMix > 0.0 && rimWidth > 0.0 && rimAmount != 0.0 && -sd < rimWidth) {
        float outerDist = nativeGlassDisplacement(sd, 1.0 / rimWidth, rimAmount);
        half4 outer = content.eval(keepInside(coord + grad * outerDist, bounds));
        float weight = nativeGlassRefractionWeight(sd, -rimWidth, 0.0, rimMix);
        c = mix(c, outer, half(weight));
    }
    return face(c);
}"""

/**
 * iOS 27 Liquid Glass, measured model (shayann07/liquidglass, docs/research/measured-model.md,
 * Apache-2.0; fitted to pixel captures of iOS 27). Runs after the single normal blur pass
 * built in `measuredGlass()`.
 *  1. bevel lens over a band W = 0.6 x corner radius, sampled INWARD only, with the resting plateau
 *     (0.14..0.38 W all show the backdrop from 0.55 W inside, easing to identity by 0.76 W);
 *  2. tiny dispersion in the outermost rows only;
 *  3. tone: blend toward the tint, a lift and a mid-tone bow on luma;
 *  4. chroma: colour kept and boosted around its luma with per-channel gains g0 + g1 * y;
 *  5. rim bead: thin additive white just inside the edge, on the top and bottom runs.
 * Taps: 1 per pixel, 3 only in the outer 0.28 W when dispersion is on.
 */
@Language("AGSL")
internal const val MeasuredGlassShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float bandScale;
uniform float lensStrength;
uniform float dispersion;
uniform float pxPerDp;
uniform float tintAlpha;
uniform float3 tintColor;
uniform float lift;
uniform float bow;
uniform float3 chromaGain;
uniform float3 chromaSlope;
uniform float rimPeak;
uniform float lumaMax;

$RoundedRectSDF

float restMap(float u) {
    if (u < 0.14) return 0.55 + 0.10 * (0.14 - u) / 0.14;
    if (u < 0.38) return 0.55;
    if (u < 0.76) return mix(0.55, 0.76, (u - 0.38) / 0.38);
    return u;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = (coord + offset) - halfSize;
    float radius = radiusAt(p, cornerRadii);
    float minHalf = min(halfSize.x, halfSize.y);

    float sd = sdRoundedRect(p, halfSize, radius);
    float depth = max(-sd, 0.0);
    float W = min(0.6 * radius * bandScale, minHalf);

    float2 n = float2(0.0);
    float4 c = float4(0.0);
    if (sd <= 0.0 && W >= 1.0 && depth < 0.76 * W + 1.0) {
        float u = depth / W;
        float2 g = gradSdRoundedRect(p, halfSize, min(radius * 1.5, minHalf));
        float gl = length(g);
        if (gl > 0.0001) n = g / gl;

        float capsule = radius >= minHalf - 0.5 ? 1.0 : 0.0;
        float2 q = abs(p) - (halfSize - float2(radius));
        float arc = max(capsule, smoothstep(-0.2 * radius, 0.0, min(q.x, q.y)));
        float sStraight = min(u + 0.06, max(u, 0.76));
        float sEff = mix(sStraight, restMap(u), arc);
        float shift = max(sEff - u, 0.0) * W * lensStrength;

        c = float4(content.eval(coord - n * shift));
        if (dispersion > 0.0005 && u < 0.28) {
            float dw = dispersion * W;
            float4 r = float4(content.eval(coord - n * (shift + dw)));
            float4 b = float4(content.eval(coord - n * max(shift - dw, 0.0)));
            // Mix in premultiplied space, keep the centre tap's alpha.
            c = float4(r.r, c.g, b.b, c.a);
        }
    } else {
        if (sd > 0.0) return content.eval(coord);
        float2 g = gradSdRoundedRect(p, halfSize, min(radius * 1.5, minHalf));
        float gl = length(g);
        if (gl > 0.0001) n = g / gl;
        c = float4(content.eval(coord));
    }

    float a = c.a;
    if (a <= 0.0) return half4(0.0);
    float3 x = clamp(c.rgb / a, 0.0, 1.0);

    // Soft knee (same as the old face()): above lumaMax, brightness rises at a quarter of the rate.
    float kl = dot(x, float3(0.213, 0.715, 0.072));
    if (kl > lumaMax) {
        float target = lumaMax + (kl - lumaMax) * 0.25;
        x *= target / kl;
    }

    float3 w709 = float3(0.2126, 0.7152, 0.0722);
    float y = dot(x, w709);
    float toneY = (1.0 - tintAlpha) * y + tintAlpha * dot(tintColor, w709) + lift + bow * y * (1.0 - y);
    float3 outc = float3(toneY) + (chromaGain + chromaSlope * y) * (x - float3(y));
    outc = clamp(outc, 0.0, 1.0);

    float dd = depth / pxPerDp;
    if (rimPeak > 0.0 && dd <= 4.0) {
        float e = (dd - 0.33) / 0.45;
        float bead = exp(-(e * e)) + 0.08 * exp(-max(dd - 0.6, 0.0) / 1.33);
        float lobe = pow(abs(n.y), 8.0);
        outc = clamp(outc + float3(rimPeak * bead * lobe), 0.0, 1.0);
    }
    return half4(half3(outc * a), half(a));
}"""

/**
 * iOS 27 liquid-glass AGSL shader: paraxial thin-prism refraction, dual-layer frost cloud + frostClamp,
 * CoreAnimation `uFace` tone mapping (`faceBlack..faceWhite`, `faceMaxLuma`, `faceFillAlpha`, perimeter bleed),
 * Rec.709 adaptive saturation, VQ5 meniscus edgeAbsorption, dual-lobe rimLight, and linear-burn hairline.
 */
@Language("AGSL")
internal const val Ios27GlassShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
layout(color) uniform half4 glassColor;
uniform float bodyMode;
uniform float saturation;
uniform float thickness;
uniform float refractiveIndex;
uniform float lightFromTop;
uniform float rimLight;
uniform float rimShade;
uniform float rimShadeEnds;
uniform float bodyShade;
uniform float dprScale;
uniform float frostRadius;
uniform float frostOpacity;
uniform float frostClamp;
uniform float blurWeight;
uniform float edgeAbsorption;
uniform float4 uFace;
uniform float4 uFaceExtra;

$RoundedRectSDF

float3 sampleFrostCloud(float2 p, float2 grad, float rimDist, float pxScale, float3 LUMA) {
    float2 inward = grad * max(0.0, 2.0 * pxScale - rimDist);
    float2 cPos = clamp(p - inward, float2(0.5), size - float2(0.5));
    float r = frostRadius;
    float r1 = r * 0.35;
    float r2 = r * 0.85;
    float rD = r * 0.55;
    float slope = blurWeight - 1.0;

    float3 acc = float3(0.0);
    float wsum = 0.0;

    // 13-tap weighted Gaussian cloud disc matching blurWeight + 8pt blur fill.
    float2 o0 = float2(0.0, 0.0);
    float2 o1 = float2(r1, 0.0);
    float2 o2 = float2(-r1, 0.0);
    float2 o3 = float2(0.0, r1);
    float2 o4 = float2(0.0, -r1);
    float2 o5 = float2(rD, rD);
    float2 o6 = float2(-rD, rD);
    float2 o7 = float2(rD, -rD);
    float2 o8 = float2(-rD, -rD);
    float2 o9 = float2(r2, 0.0);
    float2 o10 = float2(-r2, 0.0);
    float2 o11 = float2(0.0, r2);
    float2 o12 = float2(0.0, -r2);

    float2 maxC = size - float2(0.5);
    half4 t0 = content.eval(clamp(cPos + o0, float2(0.5), maxC));
    float3 c0 = t0.a > 0.001 ? float3(t0.rgb) / float(t0.a) : float3(0.0);
    float w0 = 0.18 * max(0.05, 1.0 + slope * dot(c0, LUMA));
    acc += w0 * c0; wsum += w0;

    half4 t1 = content.eval(clamp(cPos + o1, float2(0.5), maxC));
    float3 c1 = t1.a > 0.001 ? float3(t1.rgb) / float(t1.a) : float3(0.0);
    float w1 = 0.105 * max(0.05, 1.0 + slope * dot(c1, LUMA));
    acc += w1 * c1; wsum += w1;

    half4 t2 = content.eval(clamp(cPos + o2, float2(0.5), maxC));
    float3 c2 = t2.a > 0.001 ? float3(t2.rgb) / float(t2.a) : float3(0.0);
    float w2 = 0.105 * max(0.05, 1.0 + slope * dot(c2, LUMA));
    acc += w2 * c2; wsum += w2;

    half4 t3 = content.eval(clamp(cPos + o3, float2(0.5), maxC));
    float3 c3 = t3.a > 0.001 ? float3(t3.rgb) / float(t3.a) : float3(0.0);
    float w3 = 0.105 * max(0.05, 1.0 + slope * dot(c3, LUMA));
    acc += w3 * c3; wsum += w3;

    half4 t4 = content.eval(clamp(cPos + o4, float2(0.5), maxC));
    float3 c4 = t4.a > 0.001 ? float3(t4.rgb) / float(t4.a) : float3(0.0);
    float w4 = 0.105 * max(0.05, 1.0 + slope * dot(c4, LUMA));
    acc += w4 * c4; wsum += w4;

    half4 t5 = content.eval(clamp(cPos + o5, float2(0.5), maxC));
    float3 c5 = t5.a > 0.001 ? float3(t5.rgb) / float(t5.a) : float3(0.0);
    float w5 = 0.06 * max(0.05, 1.0 + slope * dot(c5, LUMA));
    acc += w5 * c5; wsum += w5;

    half4 t6 = content.eval(clamp(cPos + o6, float2(0.5), maxC));
    float3 c6 = t6.a > 0.001 ? float3(t6.rgb) / float(t6.a) : float3(0.0);
    float w6 = 0.06 * max(0.05, 1.0 + slope * dot(c6, LUMA));
    acc += w6 * c6; wsum += w6;

    half4 t7 = content.eval(clamp(cPos + o7, float2(0.5), maxC));
    float3 c7 = t7.a > 0.001 ? float3(t7.rgb) / float(t7.a) : float3(0.0);
    float w7 = 0.06 * max(0.05, 1.0 + slope * dot(c7, LUMA));
    acc += w7 * c7; wsum += w7;

    half4 t8 = content.eval(clamp(cPos + o8, float2(0.5), maxC));
    float3 c8 = t8.a > 0.001 ? float3(t8.rgb) / float(t8.a) : float3(0.0);
    float w8 = 0.06 * max(0.05, 1.0 + slope * dot(c8, LUMA));
    acc += w8 * c8; wsum += w8;

    half4 t9 = content.eval(clamp(cPos + o9, float2(0.5), maxC));
    float3 c9 = t9.a > 0.001 ? float3(t9.rgb) / float(t9.a) : float3(0.0);
    float w9 = 0.04 * max(0.05, 1.0 + slope * dot(c9, LUMA));
    acc += w9 * c9; wsum += w9;

    half4 t10 = content.eval(clamp(cPos + o10, float2(0.5), maxC));
    float3 c10 = t10.a > 0.001 ? float3(t10.rgb) / float(t10.a) : float3(0.0);
    float w10 = 0.04 * max(0.05, 1.0 + slope * dot(c10, LUMA));
    acc += w10 * c10; wsum += w10;

    half4 t11 = content.eval(clamp(cPos + o11, float2(0.5), maxC));
    float3 c11 = t11.a > 0.001 ? float3(t11.rgb) / float(t11.a) : float3(0.0);
    float w11 = 0.04 * max(0.05, 1.0 + slope * dot(c11, LUMA));
    acc += w11 * c11; wsum += w11;

    half4 t12 = content.eval(clamp(cPos + o12, float2(0.5), maxC));
    float3 c12 = t12.a > 0.001 ? float3(t12.rgb) / float(t12.a) : float3(0.0);
    float w12 = 0.04 * max(0.05, 1.0 + slope * dot(c12, LUMA));
    acc += w12 * c12; wsum += w12;

    return acc / max(wsum, 0.0001);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float rimDist = max(0.0, -sd);

    float pxScale = max(0.1, dprScale);
    float hairline = (1.0 - smoothstep(0.75 * pxScale, 2.0 * pxScale, rimDist))
                   * (1.0 - step(max(thickness - 0.1, 0.5), rimDist));

    // Paraxial thin-prism lens (liquid_glass_render.frag lines 624-666).
    float2 sampleCoord = coord;
    if (thickness > 0.01 && rimDist < thickness) {
        float normalLen = clamp(1.0 - rimDist / thickness, 0.0, 1.0);
        float2 normalXY = grad * normalLen;
        float2 displacement = -normalXY * (refractiveIndex - 1.0) * normalLen * (thickness * 8.0);
        float maxReach = 0.5 * min(size.x, size.y);
        float reachSq = dot(displacement, displacement);
        if (reachSq > maxReach * maxReach) {
            displacement *= maxReach / sqrt(reachSq);
        }
        sampleCoord = coord + displacement * (1.0 - hairline);
    }

    half4 raw = content.eval(clamp(sampleCoord, float2(0.5), size - float2(0.5)));
    float a = float(raw.a);
    float3 rgb = a > 0.001 ? float3(raw.rgb) / a : float3(0.0);

    float3 LUMA = float3(0.2126, 0.7152, 0.0722);

    // Dual-layer iOS 27 frost (crisp refracted ghost + 8 pt weighted cloud + directional Lighten/Darken).
    if (frostOpacity > 0.001 && frostRadius > 0.1 && hairline < 0.999) {
        float3 cloud = sampleFrostCloud(coord, grad, rimDist, pxScale, LUMA);
        float op = clamp(frostOpacity, 0.0, 1.0);
        float3 normalFill = mix(rgb, cloud, op);
        bool useFaceForFrost = (uFace.y > uFace.x) && (bodyMode < 0.5);
        float3 frostedRgb;
        if (useFaceForFrost && abs(frostClamp) > 0.001) {
            float dirStrength = clamp(abs(frostClamp) / 0.40, 0.0, 1.0)
                              * (frostClamp > 0.0 ? 0.90 : 0.75);
            float3 dirTarget = frostClamp > 0.0 ? max(normalFill, cloud) : min(normalFill, cloud);
            frostedRgb = mix(normalFill, dirTarget, dirStrength);
        } else {
            float3 held = frostClamp > 0.0 ? max(rgb, cloud - frostClamp)
                        : frostClamp < 0.0 ? min(rgb, cloud - frostClamp)
                        : rgb;
            frostedRgb = mix(held, cloud, op);
        }
        rgb = mix(frostedRgb, rgb, hairline);
    }

    float backdropLuma = dot(rgb, LUMA);
    float adaptiveStrength = mix(1.2, 0.8, backdropLuma);
    float4 gc = float4(glassColor);
    float glassChroma = max(max(gc.r, gc.g), gc.b) - min(min(gc.r, gc.g), gc.b);
    bool hasChromaticTint = (glassChroma > 0.04) && (gc.a > 0.001);
    bool useFaceModel = (uFace.y > uFace.x) && (bodyMode < 0.5);

    if (useFaceModel) {
        if (hairline < 0.999) {
            float faceL = clamp(backdropLuma, 0.0, 1.0);
            float mappedL = uFace.x + (uFace.y - uFace.x) * faceL;
            float3 faceRgb = clamp(float3(mappedL) + (rgb - float3(faceL)) * uFaceExtra.x, 0.0, 1.0);
            float outL = dot(faceRgb, LUMA);
            if (uFace.z > 0.001 && outL > uFace.z) {
                faceRgb *= uFace.z / max(outL, 0.001);
            }
            if (uFace.w > 0.001) {
                faceRgb = mix(faceRgb, float3(1.0), uFace.w);
            } else if (uFace.w < -0.001) {
                faceRgb = mix(faceRgb, float3(0.0), -uFace.w);
            }
            if (uFaceExtra.y > 0.001 && thickness > 0.01) {
                float bleedBand = 1.0 - smoothstep(0.0, thickness * 1.4, rimDist);
                float bleedMix = bleedBand * bleedBand * uFaceExtra.y * 0.35;
                float3 bleedTarget = uFaceExtra.z >= 0.0
                    ? clamp(float3(0.9 + 0.1 * faceL) + (rgb - float3(faceL)) * 1.2, 0.0, 1.0)
                    : clamp(float3(0.125 + 0.375 * min(faceL, uFace.z)) + (rgb - float3(faceL)), 0.0, 1.0);
                faceRgb = mix(faceRgb, bleedTarget, bleedMix);
            }
            rgb = mix(faceRgb, rgb, hairline);
        }
        if (hasChromaticTint) {
            float lum = clamp(dot(rgb, LUMA), 0.0, 1.0);
            float3 darkTint = gc.rgb * 0.45;
            float3 brightTint = mix(gc.rgb, float3(1.0), 0.35);
            float3 bracketed = mix(darkTint, brightTint, lum);
            rgb = mix(rgb, bracketed, gc.a * (1.0 - hairline));
        }
    } else {
        float gcAlpha = gc.a * (1.0 - hairline);
        if (gcAlpha > 0.001) {
            float3 directMix = mix(rgb, gc.rgb, gcAlpha);
            if (bodyMode > 0.5) {
                rgb = directMix;
            } else {
                float glassLuma = dot(gc.rgb, LUMA);
                float3 tinted = clamp(gc.rgb + (backdropLuma - glassLuma), 0.0, 1.0);
                float chromaWeight = clamp(glassChroma * 8.0, 0.0, 1.0);
                float3 luminosityMix = mix(rgb, tinted, gcAlpha);
                rgb = mix(directMix, luminosityMix, chromaWeight);
            }
        }
        float sat = mix(saturation * adaptiveStrength, 1.0, hairline);
        float luma = dot(rgb, LUMA);
        rgb = clamp(mix(float3(luma), rgb, sat), 0.0, 1.0);
        if (gcAlpha > 0.001) {
            rgb = mix(rgb, gc.rgb, gcAlpha * 0.12 * (adaptiveStrength - 1.0) * (1.0 - bodyMode));
        }
        if (bodyShade > 0.0) {
            float shadeLuma = dot(rgb, LUMA);
            rgb *= 1.0 - bodyShade * shadeLuma * shadeLuma;
        }
    }

    // Light axis: top is -y in screen coordinates.
    float2 lightDir = float2(0.0, lightFromTop > 0.5 ? -1.0 : 1.0);
    float litness = dot(grad, lightDir);

    // VQ5 meniscus edge absorption (liquid_glass_render.frag lines 1256-1263).
    if (edgeAbsorption > 0.001 && rimDist < thickness && thickness >= 0.01) {
        float r_rim = clamp(1.0 - rimDist / thickness, 0.0, 1.0);
        float lensThickness = sqrt(max(0.0, 1.0 - r_rim * r_rim));
        float rimThickness = 1.0 - lensThickness;
        float dirScale = mix(1.4, 0.6, litness * 0.5 + 0.5);
        float absorption = 1.0 - sqrt(rimThickness) * edgeAbsorption * dirScale;
        rgb *= max(0.0, absorption);
    }

    // iOS 27 rim light (liquid_glass_render.frag lines 1370-1394).
    if (rimLight > 0.001 && rimDist < 30.0 * pxScale) {
        float lit = max(litness, 0.0);
        float opp = max(-litness, 0.0);
        float lobe = lit * lit * lit * lit + 0.85 * opp * opp * opp * opp;
        float inset = max(0.0, rimDist - 2.25 * pxScale) / pxScale;
        float core = exp(-inset / 1.5);
        float tail = exp(-inset / 8.0);
        float bodyLuma = clamp(dot(rgb, LUMA), 0.0, 1.0);
        float ease = pow(max(1.0 - bodyLuma, 0.0), 0.3);
        float glow = rimLight * lobe * ease * (0.175 * core + 0.035 * tail) * (1.0 - hairline);
        rgb = clamp(rgb + float3(glow), 0.0, 1.0);
    }

    // iOS 27 hairline darkening (liquid_glass_render.frag lines 1407-1426).
    if (hairline > 0.0 && rimShade > 0.001) {
        float across = max(1.0 - litness * litness, 0.0);
        float shade = rimShade * 0.314 * mix(rimShadeEnds, 1.0, across);
        rgb = max(rgb - float3(shade * hairline), 0.0);
    }

    return half4(half3(rgb * a), half(a));
}"""
