package com.codetrio.spatialflow.ui.player.share.theme

import android.graphics.Bitmap
import android.graphics.Color
import com.codetrio.spatialflow.ui.player.BitmapResolver
import com.codetrio.spatialflow.ui.player.imageResolve

/**
 * Single source of truth for GLSL ES 2.0 shaders shared between the live Share Lyrics preview
 * ([ShareFluidEglView] / [ShareForegroundEglView]) and Media3 Transformer export ([VideoGlEffects.kt]).
 *
 * Compatible with `minSdk 25+` (OpenGL ES 2.0). All fragment shaders use `highp float` when
 * supported so `u_time`, hashes, and snow drift stay smooth without quantization stutter.
 */
internal object SeasonalShadersGlsl {

    const val SHARE_QUAD_VERTEX_SHADER = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
}
"""

    /**
     * Shared procedural snowfall GLSL functions (fixed deterministic 2D hash, soft round flakes,
     * gentle sinusoidal side drift, scaled proportionally to output resolution).
     */
    private const val SNOW_HELPER_GLSL = """
float hash12(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
  vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.xx + p3.yz) * p3.zy);
}

float snowLayer(vec2 uv, float aspect, float t, float scale, float speed, float radius, float softness, float spawnThreshold, float seed) {
  // Keep flakes round regardless of aspect ratio
  vec2 p = vec2(uv.x * aspect, uv.y) * scale;
  // Scroll downward continuously as clip-relative time increases
  p.y -= t * speed;
  // Gentle horizontal wind wave
  float wind = sin(t * (0.28 + seed * 0.01) + uv.y * 2.4 + seed) * 0.16;
  p.x += wind;

  vec2 cell = floor(p);
  vec2 local = fract(p) - 0.5;
  vec2 rnd = hash22(cell + seed);

  // Sparse visibility so snowfall reads as a calm dusting, not a blizzard
  if (rnd.x < spawnThreshold) return 0.0;

  float driftPhase = rnd.y * 6.2831853 + seed;
  float driftX = sin(t * (0.65 + rnd.x * 0.55) + driftPhase) * 0.22;
  float driftY = cos(t * (0.45 + rnd.y * 0.35) + driftPhase) * 0.08;
  vec2 offset = (rnd - 0.5) * 0.42 + vec2(driftX, driftY);

  float sizeVar = mix(0.60, 1.25, hash12(cell + seed * 1.7));
  float r = radius * sizeVar;
  float d = length(local - offset);
  return smoothstep(r + softness, max(r * 0.22, 0.001), d);
}
"""

    /**
     * Shared foreground seasonal helper:
     * - Top-edge draped catenary string lights with warm bulbs, cheap radial halos (no real-time
     *   blur!), and slow calm deterministic twinkle (0.45..1.05 rad/s — zero harsh flashing).
     * - 1 sparse faint foreground snow layer fading away near the bottom watermark.
     * Outputs premultiplied RGBA (`rgb` already multiplied by `a`).
     */
    private const val FOREGROUND_HELPER_GLSL = """
vec4 computeSeasonalForeground(vec2 uvTopDown, vec2 res, float t, float lightsEnabled, float snowStrength, float seed) {
  float aspect = res.x / max(res.y, 1.0);
  vec3 premultRgb = vec3(0.0);
  float totalA = 0.0;

  // 1. Draped top-edge warm string lights
  if (lightsEnabled > 0.5) {
    float sag = 0.042;
    float baseLineY = 0.036;
    float wireCenter = (uvTopDown.x - 0.5) * 2.0;
    float wireY = baseLineY + sag * (1.0 - wireCenter * wireCenter);

    // Subtle dark-warm wire cord
    float wireDist = abs(uvTopDown.y - wireY);
    float wireA = smoothstep(0.0028, 0.0008, wireDist) * 0.38;
    premultRgb += vec3(0.10, 0.07, 0.05) * wireA;
    totalA = max(totalA, wireA);

    // 8 evenly spaced warm bulbs along the draped wire
    const int BULB_COUNT = 8;
    for (int i = 0; i < BULB_COUNT; i++) {
      float fi = float(i);
      float bx = (fi + 0.5) / float(BULB_COUNT);
      float bNorm = (bx - 0.5) * 2.0;
      float by = baseLineY + sag * (1.0 - bNorm * bNorm) + 0.011;

      vec2 diff = vec2((uvTopDown.x - bx) * aspect, uvTopDown.y - by);
      float d = length(diff);

      // Slow, calm asynchronous twinkle (0.45..1.05 rad/s — zero fast flashing)
      float h = hash12(vec2(fi * 3.17, seed));
      float freq = mix(0.45, 1.05, h);
      float phase = h * 6.2831853 + fi * 1.1;
      float waveA = 0.5 + 0.5 * sin(t * freq + phase);
      float waveB = 0.5 + 0.5 * sin(t * (freq * 0.57) + phase * 1.7);
      float twinkle = mix(0.68, 1.0, waveA * 0.65 + waveB * 0.35);

      // Soft warm color variation across bulbs (warm gold, amber, soft cream, gentle coral)
      int cIdx = i - (i / 4) * 4;
      vec3 bulbCol = vec3(1.0, 0.89, 0.64);
      if (cIdx == 1) bulbCol = vec3(1.0, 0.79, 0.43);
      else if (cIdx == 2) bulbCol = vec3(1.0, 0.65, 0.48);
      else if (cIdx == 3) bulbCol = vec3(1.0, 0.94, 0.78);

      // Cheap radial halo glow + crisp bulb core (no real-time blur!)
      float halo = exp(-d * d * 1050.0) * 0.20 * twinkle;
      float outerHalo = exp(-d * d * 240.0) * 0.06 * twinkle;
      float core = smoothstep(0.0105, 0.0038, d) * twinkle;

      vec3 lightContrib = bulbCol * (core * 1.0 + halo + outerHalo) + vec3(1.0, 0.98, 0.92) * (core * 0.35);
      float lightA = clamp(core * 0.95 + halo + outerHalo, 0.0, 1.0);

      // Premultiplied additive accumulation over background
      premultRgb = premultRgb + lightContrib * (1.0 - totalA * 0.35);
      totalA = clamp(totalA + lightA * (1.0 - totalA), 0.0, 1.0);
    }
  }

  // 2. Very sparse faint foreground snow layer (keeps lyrics and bottom watermark crystal clear)
  if (snowStrength > 0.01) {
    float fgFlake = snowLayer(uvTopDown, aspect, t, 6.2, 0.50, 0.046, 0.055, 0.85, seed + 51.3);
    // Fade gently away near the bottom watermark & mid lyric center
    float watermarkFade = smoothstep(0.95, 0.74, uvTopDown.y);
    float fgA = fgFlake * 0.12 * snowStrength * watermarkFade;
    vec3 snowCol = vec3(1.0, 0.98, 0.95);
    premultRgb = premultRgb + snowCol * fgA * (1.0 - totalA);
    totalA = clamp(totalA + fgA * (1.0 - totalA), 0.0, 1.0);
  }

  return vec4(clamp(premultRgb, 0.0, 1.0), clamp(totalA, 0.0, 1.0));
}
"""

    /**
     * Ports the existing player Fluid look ([SpatialFloatingLightView] + [FluidShaderBackground]
     * + `NonCanvasPaletteOverlay`) + 2 procedural back snow layers in ONE GLSL ES 2.0 pass:
     * - Pre-processed `2.0x` saturated, dimmed, blurred album cover with smooth continuous UV drift.
     * - Exact 3-blob Lissajous fluid shader (`b1`, `b2`, `b3`) and vignette.
     * - Exact `NonCanvasPaletteOverlay` vertical gradient (`0.30 / 0.20 / 0.15`).
     * - Cover tint/dim control (`u_coverMix`, `u_coverDim`) so Christmas red/green/gold clearly show.
     * - 2 depth layers of procedural back snowfall (`u_snowBackStrength`, `u_seed`).
     * - IGN dithering to prevent MP4 color banding; premultiplied alpha output.
     */
    const val SHARE_FLUID_FRAGMENT_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform vec2 u_resolution;
uniform float u_time;
uniform sampler2D u_coverTex;
uniform float u_hasCover;
uniform float u_coverMix;
uniform float u_coverDim;
uniform float u_flipCoverY;
uniform vec4 u_colorBg;
uniform vec4 u_color1;
uniform vec4 u_color2;
uniform vec4 u_color3;
uniform vec4 u_overlayTop;
uniform vec4 u_overlayMid;
uniform vec4 u_overlayBot;
uniform float u_scrimTopAlpha;
uniform float u_scrimBotAlpha;
uniform float u_snowBackStrength;
uniform float u_seed;

varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

$SNOW_HELPER_GLSL

void main() {
  vec2 uv = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);

  // Ported FluidShaderBackground.kt 3-blob Lissajous motion (continuous, zero wrap-around)
  vec2 b1 = vec2(
    0.30 + 0.22 * sin(u_time * 0.40) + 0.06 * cos(u_time * 0.29),
    0.25 + 0.15 * cos(u_time * 0.51) + 0.05 * sin(u_time * 0.36)
  );
  vec2 b2 = vec2(
    0.72 + 0.16 * cos(u_time * 0.40) + 0.07 * sin(u_time * 0.33),
    0.50 + 0.20 * sin(u_time * 0.47) + 0.04 * cos(u_time * 0.27)
  );
  vec2 b3 = vec2(
    0.42 + 0.18 * sin(u_time * 0.28) + 0.08 * cos(u_time * 0.45),
    0.78 + 0.11 * cos(u_time * 0.57) + 0.06 * sin(u_time * 0.24)
  );

  float w1 = smoothstep(0.75, 0.0, length(uv - b1));
  float w2 = smoothstep(0.80, 0.0, length(uv - b2));
  float w3 = smoothstep(0.70, 0.0, length(uv - b3));

  vec3 fluid = u_colorBg.rgb;
  fluid = mix(fluid, u_color1.rgb, w1 * 0.60);
  fluid = mix(fluid, u_color2.rgb, w2 * 0.55);
  fluid = mix(fluid, u_color3.rgb, w3 * 0.45);

  float vignette = smoothstep(0.85, 0.25, length(uv - vec2(0.5, 0.5)));
  fluid *= (0.55 + 0.45 * vignette);

  vec3 color = fluid;
  if (u_hasCover > 0.5) {
    float zoom = 1.18 + 0.06 * sin(u_time * 0.19);
    vec2 pan = vec2(
      0.045 * sin(u_time * 0.13 + 0.4),
      0.045 * cos(u_time * 0.11 + 1.1)
    );
    vec2 coverUv = (uv - vec2(0.5)) / zoom + vec2(0.5) + pan;
    coverUv = clamp(coverUv, vec2(0.002), vec2(0.998));
    if (u_flipCoverY > 0.5) {
      coverUv.y = 1.0 - coverUv.y;
    }
    vec3 cover = texture2D(u_coverTex, coverUv).rgb * u_coverDim;
    color = mix(fluid, mix(cover, fluid, 0.42), clamp(u_coverMix, 0.0, 1.0));
  }

  // NonCanvasPaletteOverlay vertical gradient (0.30 / 0.20 / 0.15)
  float gT = clamp(uv.y, 0.0, 1.0);
  vec3 overlayRgb = gT < 0.5
    ? mix(u_overlayTop.rgb, u_overlayMid.rgb, gT * 2.0)
    : mix(u_overlayMid.rgb, u_overlayBot.rgb, (gT - 0.5) * 2.0);
  float overlayAlpha = gT < 0.5
    ? mix(0.30, 0.20, gT * 2.0)
    : mix(0.20, 0.15, (gT - 0.5) * 2.0);
  color = mix(color, overlayRgb, overlayAlpha);

  float scrimA = mix(u_scrimTopAlpha, u_scrimBotAlpha, gT);
  color *= (1.0 - scrimA);

  // 2 sparse procedural back snow layers (far dim/blurry + mid soft-round) behind lyrics
  if (u_snowBackStrength > 0.01) {
    float farFlake = snowLayer(uv, aspect, u_time, 12.5, 0.24, 0.042, 0.095, 0.72, u_seed + 3.1);
    float midFlake = snowLayer(uv, aspect, u_time, 8.2, 0.38, 0.048, 0.068, 0.78, u_seed + 19.7);
    vec3 snowTint = vec3(1.0, 0.97, 0.92);
    float backSnow = clamp((farFlake * 0.18 + midFlake * 0.26) * u_snowBackStrength, 0.0, 0.36);
    color = mix(color, snowTint, backSnow);
  }

  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(color + d, 0.0, 1.0), 1.0);
}
"""

    /**
     * Transparent overlay shader for live preview ([ShareForegroundEglView]).
     * Outputs premultiplied RGBA directly over the lyrics layer.
     */
    const val SHARE_FOREGROUND_OVERLAY_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform vec2 u_resolution;
uniform float u_time;
uniform float u_lightsEnabled;
uniform float u_snowStrength;
uniform float u_seed;

varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

$SNOW_HELPER_GLSL
$FOREGROUND_HELPER_GLSL

void main() {
  vec2 uvTopDown = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
  vec4 fg = computeSeasonalForeground(uvTopDown, u_resolution, u_time, u_lightsEnabled, u_snowStrength, u_seed);
  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(fg.rgb + d * fg.a, 0.0, fg.a), fg.a);
}
"""

    /**
     * Export shader compositing the exact same [computeSeasonalForeground] pass over Media3's
     * `uTexSampler` frame using premultiplied alpha + IGN dithering.
     */
    const val SHARE_FOREGROUND_COMPOSITE_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uTexSampler;
uniform vec2 u_resolution;
uniform float u_time;
uniform float u_lightsEnabled;
uniform float u_snowStrength;
uniform float u_seed;

varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

$SNOW_HELPER_GLSL
$FOREGROUND_HELPER_GLSL

void main() {
  vec4 back = texture2D(uTexSampler, vTexSamplingCoord);
  vec2 uvTopDown = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
  vec4 fg = computeSeasonalForeground(uvTopDown, u_resolution, u_time, u_lightsEnabled, u_snowStrength, u_seed);
  vec3 comp = fg.rgb + back.rgb * (1.0 - fg.a);
  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(comp + d, 0.0, 1.0), 1.0);
}
"""

    /**
     * Shared YouTube video background fragment body (center-crop fill, readability dim scrim,
     * optional light warm seasonal tint, 2 procedural back snow layers, and IGN dithering).
     * Used verbatim by both preview (`samplerExternalOES`) and export (`sampler2D`).
     */
    private const val VIDEO_BG_BODY_GLSL = """
uniform vec2 u_resolution;
uniform float u_time;
uniform vec2 u_cropScale;
uniform float u_dimFactor;
uniform vec4 u_tintColor;
uniform float u_tintStrength;
uniform float u_snowBackStrength;
uniform float u_seed;

varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

$SNOW_HELPER_GLSL

void main() {
  vec2 uvTopDown = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
  float aspect = u_resolution.x / max(u_resolution.y, 1.0);

  vec2 centered = (uvTopDown - vec2(0.5)) / max(u_cropScale, vec2(0.001)) + vec2(0.5);
  vec2 sampleUv = clamp(centered, vec2(0.0), vec2(1.0));
  vec3 vid = sampleVideoTex(sampleUv).rgb;

  // Readability dim + subtle vertical vignette so white lyrics remain crystal clear
  float vig = smoothstep(0.95, 0.25, length(uvTopDown - vec2(0.5, 0.5)));
  vec3 color = vid * u_dimFactor * (0.78 + 0.22 * vig);

  // Light warm seasonal tint only (never overpowers real video footage)
  if (u_tintStrength > 0.001) {
    color = mix(color, color * 0.55 + u_tintColor.rgb * 0.45, clamp(u_tintStrength, 0.0, 0.45));
  }

  // 2 sparse procedural back snow layers (far dim/blurry + mid soft) behind lyrics
  if (u_snowBackStrength > 0.01) {
    float farFlake = snowLayer(uvTopDown, aspect, u_time, 12.5, 0.24, 0.042, 0.095, 0.72, u_seed + 3.1);
    float midFlake = snowLayer(uvTopDown, aspect, u_time, 8.2, 0.38, 0.048, 0.068, 0.78, u_seed + 19.7);
    vec3 snowTint = vec3(1.0, 0.97, 0.92);
    float backSnow = clamp((farFlake * 0.16 + midFlake * 0.24) * u_snowBackStrength, 0.0, 0.34);
    color = mix(color, snowTint, backSnow);
  }

  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(color + d, 0.0, 1.0), 1.0);
}
"""

    /**
     * Preview video shader sampling ExoPlayer's `SurfaceTexture` directly via `samplerExternalOES`.
     */
    const val SHARE_VIDEO_OES_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform samplerExternalOES u_videoTex;
uniform mat4 u_texMatrix;

vec4 sampleVideoTex(vec2 uvTopDown) {
  vec4 transformed = u_texMatrix * vec4(uvTopDown.x, 1.0 - uvTopDown.y, 0.0, 1.0);
  return texture2D(u_videoTex, transformed.xy);
}

$VIDEO_BG_BODY_GLSL
"""

    /**
     * Export video shader sampling Media3 Transformer's decoded `GL_TEXTURE_2D` input frame
     * directly at 100% full output resolution.
     */
    const val SHARE_VIDEO_2D_FRAGMENT_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uTexSampler;

vec4 sampleVideoTex(vec2 uvTopDown) {
  return texture2D(uTexSampler, vec2(uvTopDown.x, 1.0 - uvTopDown.y));
}

$VIDEO_BG_BODY_GLSL
"""

    /**
     * Downsamples + center-crops an `samplerExternalOES` video frame into an RGBA `GL_TEXTURE_2D`
     * FBO prior to 2-pass separable Gaussian blur.
     */
    const val SHARE_VIDEO_OES_BLIT_SHADER = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform samplerExternalOES u_videoTex;
uniform mat4 u_texMatrix;
uniform vec2 u_cropScale;

varying vec2 vTexSamplingCoord;

void main() {
  vec2 uvTopDown = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);
  vec2 centered = (uvTopDown - vec2(0.5)) / max(u_cropScale, vec2(0.001)) + vec2(0.5);
  vec2 sampleUv = clamp(centered, vec2(0.0), vec2(1.0));
  vec4 transformed = u_texMatrix * vec4(sampleUv.x, 1.0 - sampleUv.y, 0.0, 1.0);
  gl_FragColor = vec4(texture2D(u_videoTex, transformed.xy).rgb, 1.0);
}
"""

    /**
     * Shared Dual-Kawase 5-tap downsample shader (Marius Bjørge / SIGGRAPH 2015) used identically
     * by live preview (`ShareVideoOesEglRenderer`) and MP4 export (`DualKawaseBlurEffect`).
     * Produces silky isotropic blur with zero box/comb artifacts on API 25+.
     *
     * `uHalfPixel` is `vec2(0.5 / dstW, 0.5 / dstH)` so every diagonal tap lands cleanly between
     * adjacent source texels.
     */
    const val SHARE_KAWASE_DOWN_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uTexSampler;
uniform vec2 uHalfPixel;
uniform float uOffset;
varying vec2 vTexSamplingCoord;

void main() {
  vec2 uv = vTexSamplingCoord;
  vec2 hp = uHalfPixel * uOffset;
  vec4 sum = texture2D(uTexSampler, uv) * 4.0;
  sum += texture2D(uTexSampler, clamp(uv - hp, 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv + hp, 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv + vec2(hp.x, -hp.y), 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv - vec2(hp.x, -hp.y), 0.0, 1.0));
  gl_FragColor = sum * 0.125;
}
"""

    /**
     * Shared Dual-Kawase 8-tap tent upsample shader paired with [SHARE_KAWASE_DOWN_SHADER].
     * `uHalfPixel` is `vec2(0.5 / dstW, 0.5 / dstH)`.
     */
    const val SHARE_KAWASE_UP_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uTexSampler;
uniform vec2 uHalfPixel;
uniform float uOffset;
varying vec2 vTexSamplingCoord;

void main() {
  vec2 uv = vTexSamplingCoord;
  vec2 hp = uHalfPixel * uOffset;
  vec4 sum = texture2D(uTexSampler, clamp(uv + vec2(-hp.x * 2.0, 0.0), 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv + vec2(-hp.x, hp.y), 0.0, 1.0)) * 2.0;
  sum += texture2D(uTexSampler, clamp(uv + vec2(0.0, hp.y * 2.0), 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv + vec2(hp.x, hp.y), 0.0, 1.0)) * 2.0;
  sum += texture2D(uTexSampler, clamp(uv + vec2(hp.x * 2.0, 0.0), 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv + vec2(hp.x, -hp.y), 0.0, 1.0)) * 2.0;
  sum += texture2D(uTexSampler, clamp(uv + vec2(0.0, -hp.y * 2.0), 0.0, 1.0));
  sum += texture2D(uTexSampler, clamp(uv + vec2(-hp.x, -hp.y), 0.0, 1.0)) * 2.0;
  gl_FragColor = sum * (1.0 / 12.0);
}
"""

    /**
     * Simple bilinear blit shader used when soft Fluid + back-snow effects render into a 0.5x FBO
     * on low-RAM devices and are scaled back to full output resolution.
     */
    const val SHARE_BLIT_FRAGMENT_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D u_texSampler;
varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

void main() {
  vec4 c = texture2D(u_texSampler, vTexSamplingCoord);
  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(c.rgb + d, 0.0, 1.0), c.a);
}
"""

    /**
     * Converts any lyric timestamp to small, clip-relative seconds (`>= 0f`) so GLSL `highp float`
     * keeps full sub-millisecond precision across clips of any length.
     */
    fun clipRelativeTimeSec(frameMs: Long, clipStartMs: Long): Float =
        ((frameMs - clipStartMs).coerceAtLeast(0L)) / 1000.0f

    /**
     * Produces the exact same `2.0x`-saturated, darkened, RenderScript-blurred cover bitmap used
     * by [SpatialFloatingLightView] on the player screen. Safe to call on `Dispatchers.IO`.
     */
    fun prepareBlurredFluidCover(source: Bitmap): Bitmap {
        val compressed = BitmapResolver.bitmapCompress(source, kenBurnsMode = true)
        return try {
            imageResolve(compressed, moreLight = false)
        } finally {
            if (compressed !== source) {
                compressed.recycle()
            }
        }
    }

    /**
     * Minimal 1x1 black placeholder texture bitmap used when no album cover is available so the
     * GL sampler always stays valid.
     */
    fun createFallbackCoverBitmap(): Bitmap =
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
}
