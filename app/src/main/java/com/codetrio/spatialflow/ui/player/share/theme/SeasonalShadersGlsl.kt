package com.codetrio.spatialflow.ui.player.share.theme

import android.graphics.Bitmap
import android.graphics.Color
import com.codetrio.spatialflow.ui.player.BitmapResolver
import com.codetrio.spatialflow.ui.player.imageResolve

/**
 * Single source of truth for GLSL ES 2.0 shaders shared between the live Share Lyrics preview
 * ([ShareEglShaderView]) and Media3 Transformer export ([VideoGlEffects.kt]).
 *
 * Compatible with `minSdk 25+` (OpenGL ES 2.0). All fragment shaders use `highp float` when
 * supported so `u_time` and coordinate math stay smooth without quantization stutter.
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
     * Ports the existing player Fluid look ([SpatialFloatingLightView] + [FluidShaderBackground]
     * + `NonCanvasPaletteOverlay`) into a single jump-free GLSL ES 2.0 fragment pass:
     * - Pre-processed `2.0x` saturated, dimmed, blurred album cover with smooth continuous UV drift
     *   (replacing wall-clock `RandomTransitionGenerator`).
     * - Exact 3-blob Lissajous fluid shader (`b1`, `b2`, `b3`) and vignette.
     * - Exact `NonCanvasPaletteOverlay` vertical gradient (`0.30 / 0.20 / 0.15`).
     * - Interleaved gradient noise (IGN) dithering to prevent MP4 color banding.
     * - Premultiplied alpha output.
     *
     * Time contract: `u_time` is clip-relative seconds `(frameMs - clipStartMs) / 1000.0`,
     * never device uptime or epoch time.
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

varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

void main() {
  vec2 uv = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);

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
    // Smooth deterministic KenBurns-like pan/zoom replacing RandomTransitionGenerator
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
    // Blend blurred saturated cover (player base) with moving Fluid shader blobs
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

  // Subtle vertical readability scrim matching share card
  float scrimA = mix(u_scrimTopAlpha, u_scrimBotAlpha, gT);
  color *= (1.0 - scrimA);

  // IGN dither to prevent 8-bit MP4 gradient banding
  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(color + d, 0.0, 1.0), 1.0);
}
"""

    /**
     * Simple bilinear blit shader used when soft Fluid effects render into a 0.5x FBO on low-RAM
     * devices and are scaled back to full output resolution.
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
