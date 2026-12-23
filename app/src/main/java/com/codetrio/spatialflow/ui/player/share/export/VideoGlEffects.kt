package com.codetrio.spatialflow.ui.player.share.export

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.codetrio.spatialflow.ui.player.share.theme.SeasonalShadersGlsl
import com.codetrio.spatialflow.ui.player.share.theme.ShareFluidUniforms
import com.codetrio.spatialflow.ui.player.share.theme.ShareVideoBackgroundPolicy

private const val QUAD_VERTEX_SHADER = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;
}
"""

private const val OVERLAY_COMPOSITE_SHADER = """
precision highp float;
uniform sampler2D uTexSampler;
uniform sampler2D uOverlay;
uniform float uOverlayScaleX;
uniform float uHasOverlay;
varying vec2 vTexSamplingCoord;

float ignDither(vec2 p) {
  return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

void main() {
  vec4 back = texture2D(uTexSampler, vTexSamplingCoord);
  vec4 front = texture2D(uOverlay, vec2(vTexSamplingCoord.x * uOverlayScaleX, 1.0 - vTexSamplingCoord.y)) * uHasOverlay;
  vec3 comp = front.rgb + back.rgb * (1.0 - front.a);
  float d = (ignDither(gl_FragCoord.xy) - 0.5) / 255.0;
  gl_FragColor = vec4(clamp(comp + d, 0.0, 1.0), 1.0);
}
"""

/**
 * Self-contained progressive Dual-Kawase blur pyramid (`1/2 -> 1/4 -> 1/8 -> 1/4 -> 1/2 -> full`)
 * using the exact same [SeasonalShadersGlsl.SHARE_KAWASE_DOWN_SHADER],
 * [SeasonalShadersGlsl.SHARE_KAWASE_UP_SHADER], and
 * [ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength] schedule as live preview.
 * Bypassed at `blurStrength <= 0.01f` so sharp Canvas video stays at 100% full resolution.
 */
@UnstableApi
internal class DualKawaseBlurEffect(
    private val blurStrength: Float,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        DualKawaseBlurProgram(blurStrength)
}

@OptIn(UnstableApi::class)
private class DualKawaseBlurProgram(
    private val blurStrength: Float,
) : BaseGlShaderProgram(false, 1) {
    private val params = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(blurStrength)
    private val downProgram = createQuadProgram(
        SeasonalShadersGlsl.SHARE_KAWASE_DOWN_SHADER,
        SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER
    )
    private val upProgram = createQuadProgram(
        SeasonalShadersGlsl.SHARE_KAWASE_UP_SHADER,
        SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER
    )

    private var outW = 1
    private var outH = 1
    private var l1W = 1; private var l1H = 1
    private var l2W = 1; private var l2H = 1
    private var l3W = 1; private var l3H = 1
    private var l4W = 1; private var l4H = 1
    private var l1Fbo = 0; private var l1Tex = 0
    private var l2Fbo = 0; private var l2Tex = 0
    private var l3Fbo = 0; private var l3Tex = 0
    private var l4Fbo = 0; private var l4Tex = 0
    private val prevFbo = IntArray(1)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        outW = inputWidth.coerceAtLeast(1)
        outH = inputHeight.coerceAtLeast(1)
        val newL1W = (outW / 2).coerceAtLeast(64)
        val newL1H = (outH / 2).coerceAtLeast(64)
        val newL2W = (newL1W / 2).coerceAtLeast(32)
        val newL2H = (newL1H / 2).coerceAtLeast(32)
        val newL3W = (newL2W / 2).coerceAtLeast(24)
        val newL3H = (newL2H / 2).coerceAtLeast(24)
        val newL4W = (newL3W / 2).coerceAtLeast(16)
        val newL4H = (newL3H / 2).coerceAtLeast(16)
        if (l1Fbo == 0 || l1W != newL1W || l1H != newL1H) {
            releaseFbos()
            l1W = newL1W; l1H = newL1H
            l2W = newL2W; l2H = newL2H
            l3W = newL3W; l3H = newL3H
            l4W = newL4W; l4H = newL4H
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
            val a = createLinearFbo(l1W, l1H); l1Fbo = a.first; l1Tex = a.second
            val b = createLinearFbo(l2W, l2H); l2Fbo = b.first; l2Tex = b.second
            val c = createLinearFbo(l3W, l3H); l3Fbo = c.first; l3Tex = c.second
            val d = createLinearFbo(l4W, l4H); l4Fbo = d.first; l4Tex = d.second
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])
        }
        return Size(outW, outH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)

            // 1. Progressive downsample: full -> L1 -> L2
            runPass(downProgram, inputTexId, l1Fbo, l1W, l1H, params.offset1 * 0.5f)
            runPass(downProgram, l1Tex, l2Fbo, l2W, l2H, params.offset1)

            // 2. Deeper 4-level pyramid + extra energy-preserving L3<->L4 bounces (matches preview identically)
            if (params.useLevel3) {
                runPass(downProgram, l2Tex, l3Fbo, l3W, l3H, params.offset2)
                if (params.useLevel4) {
                    runPass(downProgram, l3Tex, l4Fbo, l4W, l4H, params.offset3)
                    if (params.extraBounce1Offset > 0f) {
                        runPass(upProgram, l4Tex, l3Fbo, l3W, l3H, params.extraBounce1Offset)
                        runPass(downProgram, l3Tex, l4Fbo, l4W, l4H, params.extraBounce1Offset)
                    }
                    if (params.extraBounce2Offset > 0f) {
                        runPass(upProgram, l4Tex, l3Fbo, l3W, l3H, params.extraBounce2Offset)
                        runPass(downProgram, l3Tex, l4Fbo, l4W, l4H, params.extraBounce2Offset)
                    }
                    if (params.extraBounce3Offset > 0f) {
                        runPass(upProgram, l4Tex, l3Fbo, l3W, l3H, params.extraBounce3Offset)
                        runPass(downProgram, l3Tex, l4Fbo, l4W, l4H, params.extraBounce3Offset)
                    }
                    runPass(upProgram, l4Tex, l3Fbo, l3W, l3H, params.offset3)
                }
                runPass(upProgram, l3Tex, l2Fbo, l2W, l2H, params.offset2)
            }

            // 3. Smooth tent upsample back: L2 -> L1 -> Media3 output framebuffer
            runPass(upProgram, l2Tex, l1Fbo, l1W, l1H, params.offset1)
            runPass(upProgram, l1Tex, prevFbo[0], outW, outH, params.offset1 * 0.5f)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    private fun runPass(prog: GlProgram, srcTex: Int, dstFbo: Int, dstW: Int, dstH: Int, offset: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, dstFbo)
        GLES20.glViewport(0, 0, dstW, dstH)
        prog.use()
        prog.setSamplerTexIdUniform("uTexSampler", srcTex, 0)
        prog.setFloatsUniform("uHalfPixel", floatArrayOf(0.5f / dstW.toFloat(), 0.5f / dstH.toFloat()))
        prog.setFloatUniform("uOffset", offset)
        prog.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun createLinearFbo(w: Int, h: Int): Pair<Int, Int> {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val tex = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val fboIds = IntArray(1)
        GLES20.glGenFramebuffers(1, fboIds, 0)
        val fbo = fboIds[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        return fbo to tex
    }

    private fun releaseFbos() {
        if (l1Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l1Fbo), 0); l1Fbo = 0 }
        if (l1Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l1Tex), 0); l1Tex = 0 }
        if (l2Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l2Fbo), 0); l2Fbo = 0 }
        if (l2Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l2Tex), 0); l2Tex = 0 }
        if (l3Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l3Fbo), 0); l3Fbo = 0 }
        if (l3Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l3Tex), 0); l3Tex = 0 }
        if (l4Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l4Fbo), 0); l4Fbo = 0 }
        if (l4Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l4Tex), 0); l4Tex = 0 }
    }

    override fun release() {
        super.release()
        releaseFbos()
        try {
            downProgram.delete()
            upProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}

internal fun isLowRamOrThermallyThrottled(context: Context): Boolean {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    if (am?.isLowRamDevice == true) return true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            return true
        }
    }
    return false
}

@UnstableApi
internal class LyricsOverlayEffect(
    private val frameAt: (presentationTimeUs: Long) -> RenderedVideoFrame?,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        LyricsOverlayProgram(frameAt)
}

/**
 * Renders the shared GLSL ES 2.0 Fluid shader ([SeasonalShadersGlsl.SHARE_FLUID_FRAGMENT_SHADER])
 * directly inside Media3 Transformer's OpenGL pipeline so exported MP4 frames match the live
 * preview ([com.codetrio.spatialflow.ui.player.share.theme.ShareFluidEglView]) identically.
 *
 * When [useLowResEffects] is true (low-RAM / thermally throttled phones), only this soft Fluid
 * shader renders into a `0.5x` offscreen FBO and is bilinearly upscaled to full output resolution
 * before lyrics are composited at 100% resolution.
 */
@UnstableApi
internal class ShareFluidBackgroundEffect(
    private val uniforms: ShareFluidUniforms,
    private val blurredCover: Bitmap?,
    private val useLowResEffects: Boolean = false,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        ShareFluidBackgroundProgram(uniforms, blurredCover, useLowResEffects)
}

@OptIn(UnstableApi::class)
private class ShareFluidBackgroundProgram(
    private val uniforms: ShareFluidUniforms,
    private val blurredCover: Bitmap?,
    private val useLowResEffects: Boolean,
) : BaseGlShaderProgram(false, 1) {
    private val fluidProgram = createQuadProgram(
        SeasonalShadersGlsl.SHARE_FLUID_FRAGMENT_SHADER,
        SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER
    )
    private val blitProgram = if (useLowResEffects) {
        createQuadProgram(
            SeasonalShadersGlsl.SHARE_BLIT_FRAGMENT_SHADER,
            SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER
        )
    } else null

    private var outWidth = 1
    private var outHeight = 1
    private var fboWidth = 1
    private var fboHeight = 1
    private var coverTexId = -1
    private var hasCover = false
    private var lowResFbo = 0
    private var lowResTex = 0
    private var prevFbo = IntArray(1)

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        outWidth = inputWidth.coerceAtLeast(1)
        outHeight = inputHeight.coerceAtLeast(1)
        if (coverTexId == -1) {
            coverTexId = GlUtil.generateTexture()
            val bmp = blurredCover?.takeIf { !it.isRecycled }
            if (bmp != null) {
                GlUtil.setTexture(coverTexId, bmp)
                hasCover = true
            } else {
                val placeholder = SeasonalShadersGlsl.createFallbackCoverBitmap()
                GlUtil.setTexture(coverTexId, placeholder)
                placeholder.recycle()
                hasCover = false
            }
        }
        if (useLowResEffects) {
            fboWidth = (outWidth / 2).coerceAtLeast(1)
            fboHeight = (outHeight / 2).coerceAtLeast(1)
            releaseLowResFbo()
            val texIds = IntArray(1)
            GLES20.glGenTextures(1, texIds, 0)
            lowResTex = texIds[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lowResTex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, fboWidth, fboHeight, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
            )
            val fboIds = IntArray(1)
            GLES20.glGenFramebuffers(1, fboIds, 0)
            lowResFbo = fboIds[0]
            GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, lowResFbo)
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, lowResTex, 0
            )
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])
        } else {
            fboWidth = outWidth
            fboHeight = outHeight
        }
        return Size(outWidth, outHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val timeSec = (presentationTimeUs.coerceAtLeast(0L) / 1_000_000.0).toFloat()
            val u = uniforms
            GLES20.glDisable(GLES20.GL_BLEND)
            if (useLowResEffects && lowResFbo != 0 && blitProgram != null) {
                GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, lowResFbo)
                GLES20.glViewport(0, 0, fboWidth, fboHeight)
                drawFluidQuad(timeSec, fboWidth, fboHeight, u)

                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])
                GLES20.glViewport(0, 0, outWidth, outHeight)
                blitProgram.use()
                blitProgram.setSamplerTexIdUniform("u_texSampler", lowResTex, 0)
                blitProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } else {
                drawFluidQuad(timeSec, outWidth, outHeight, u)
            }
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    private fun drawFluidQuad(timeSec: Float, width: Int, height: Int, u: ShareFluidUniforms) {
        fluidProgram.use()
        fluidProgram.setFloatsUniform("u_resolution", floatArrayOf(width.toFloat(), height.toFloat()))
        fluidProgram.setFloatUniform("u_time", timeSec)
        fluidProgram.setSamplerTexIdUniform("u_coverTex", coverTexId, 0)
        fluidProgram.setFloatUniform("u_hasCover", if (hasCover) 1f else 0f)
        fluidProgram.setFloatUniform("u_coverMix", u.coverMix)
        fluidProgram.setFloatUniform("u_coverDim", u.coverDim)
        fluidProgram.setFloatUniform("u_flipCoverY", 0f)
        fluidProgram.setFloatsUniform("u_colorBg", floatArrayOf(u.bg.red, u.bg.green, u.bg.blue, u.bg.alpha))
        fluidProgram.setFloatsUniform("u_color1", floatArrayOf(u.color1.red, u.color1.green, u.color1.blue, u.color1.alpha))
        fluidProgram.setFloatsUniform("u_color2", floatArrayOf(u.color2.red, u.color2.green, u.color2.blue, u.color2.alpha))
        fluidProgram.setFloatsUniform("u_color3", floatArrayOf(u.color3.red, u.color3.green, u.color3.blue, u.color3.alpha))
        fluidProgram.setFloatsUniform("u_overlayTop", floatArrayOf(u.overlayTop.red, u.overlayTop.green, u.overlayTop.blue, u.overlayTop.alpha))
        fluidProgram.setFloatsUniform("u_overlayMid", floatArrayOf(u.overlayMid.red, u.overlayMid.green, u.overlayMid.blue, u.overlayMid.alpha))
        fluidProgram.setFloatsUniform("u_overlayBot", floatArrayOf(u.overlayBot.red, u.overlayBot.green, u.overlayBot.blue, u.overlayBot.alpha))
        fluidProgram.setFloatUniform("u_scrimTopAlpha", u.scrimTopAlpha)
        fluidProgram.setFloatUniform("u_scrimBotAlpha", u.scrimBotAlpha)
        fluidProgram.setFloatUniform("u_snowBackStrength", u.snowBackStrength)
        fluidProgram.setFloatUniform("u_seed", u.seed)
        fluidProgram.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun releaseLowResFbo() {
        if (lowResFbo != 0) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(lowResFbo), 0)
            lowResFbo = 0
        }
        if (lowResTex != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(lowResTex), 0)
            lowResTex = 0
        }
    }

    override fun release() {
        super.release()
        try {
            releaseLowResFbo()
            if (coverTexId != -1) {
                GlUtil.deleteTexture(coverTexId)
                coverTexId = -1
            }
            fluidProgram.delete()
            blitProgram?.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}

/**
 * Applies the shared GLSL ES 2.0 video background shader ([SeasonalShadersGlsl.SHARE_VIDEO_2D_FRAGMENT_SHADER])
 * over Media3 Transformer's full-resolution decoded YouTube video frame (readability dim, light warm
 * seasonal tint, 2 procedural back snow layers, and IGN dithering).
 *
 * YouTube video frames are NEVER downscaled by low-res mode.
 */
@UnstableApi
internal class ShareVideoBackgroundEffect(
    private val dimFactor: Float,
    private val tintColor: androidx.compose.ui.graphics.Color,
    private val tintStrength: Float,
    private val snowBackStrength: Float,
    private val seed: Float,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        ShareVideoBackgroundProgram(dimFactor, tintColor, tintStrength, snowBackStrength, seed)
}

@OptIn(UnstableApi::class)
private class ShareVideoBackgroundProgram(
    private val dimFactor: Float,
    private val tintColor: androidx.compose.ui.graphics.Color,
    private val tintStrength: Float,
    private val snowBackStrength: Float,
    private val seed: Float,
) : BaseGlShaderProgram(false, 1) {
    private val program = createQuadProgram(
        SeasonalShadersGlsl.SHARE_VIDEO_2D_FRAGMENT_SHADER,
        SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER
    )
    private var texWidth = 1
    private var texHeight = 1

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texWidth = inputWidth.coerceAtLeast(1)
        texHeight = inputHeight.coerceAtLeast(1)
        return Size(texWidth, texHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val timeSec = (presentationTimeUs.coerceAtLeast(0L) / 1_000_000.0).toFloat()
            GLES20.glDisable(GLES20.GL_BLEND)
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatsUniform("u_resolution", floatArrayOf(texWidth.toFloat(), texHeight.toFloat()))
            program.setFloatUniform("u_time", timeSec)
            // Media3 Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP already center-cropped to output size
            program.setFloatsUniform("u_cropScale", floatArrayOf(1f, 1f))
            program.setFloatUniform("u_dimFactor", dimFactor)
            program.setFloatsUniform(
                "u_tintColor",
                floatArrayOf(tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)
            )
            program.setFloatUniform("u_tintStrength", tintStrength)
            program.setFloatUniform("u_snowBackStrength", snowBackStrength)
            program.setFloatUniform("u_seed", seed)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}

/**
 * Composites the shared seasonal foreground GLSL ES 2.0 pass (top-edge twinkling string lights +
 * sparse faint front snow) over the composited video + lyrics frame using premultiplied alpha.
 */
@UnstableApi
internal class SeasonalForegroundEffect(
    private val lightsEnabled: Boolean,
    private val snowStrength: Float,
    private val seed: Float,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        SeasonalForegroundProgram(lightsEnabled, snowStrength, seed)
}

@OptIn(UnstableApi::class)
private class SeasonalForegroundProgram(
    private val lightsEnabled: Boolean,
    private val snowStrength: Float,
    private val seed: Float,
) : BaseGlShaderProgram(false, 1) {
    private val program = createQuadProgram(
        SeasonalShadersGlsl.SHARE_FOREGROUND_COMPOSITE_SHADER,
        SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER
    )
    private var texWidth = 1
    private var texHeight = 1

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texWidth = inputWidth.coerceAtLeast(1)
        texHeight = inputHeight.coerceAtLeast(1)
        return Size(texWidth, texHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val timeSec = (presentationTimeUs.coerceAtLeast(0L) / 1_000_000.0).toFloat()
            GLES20.glDisable(GLES20.GL_BLEND)
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatsUniform("u_resolution", floatArrayOf(texWidth.toFloat(), texHeight.toFloat()))
            program.setFloatUniform("u_time", timeSec)
            program.setFloatUniform("u_lightsEnabled", if (lightsEnabled) 1f else 0f)
            program.setFloatUniform("u_snowStrength", snowStrength)
            program.setFloatUniform("u_seed", seed)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}

@UnstableApi
private fun createQuadProgram(
    fragmentShader: String,
    vertexShader: String = QUAD_VERTEX_SHADER,
): GlProgram =
    try {
        GlProgram(vertexShader, fragmentShader).apply {
            setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
        }
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }

@OptIn(UnstableApi::class)
private class LyricsOverlayProgram(
    private val frameAt: (Long) -> RenderedVideoFrame?,
) : BaseGlShaderProgram(false, 1) {
    private val program = createQuadProgram(OVERLAY_COMPOSITE_SHADER)
    private var overlayTexture = -1
    private var texAllocW = -1
    private var texAllocH = -1

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            val frame = frameAt(presentationTimeUs)
            if (overlayTexture == -1) overlayTexture = GlUtil.generateTexture()
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            if (frame != null) {
                val bmp = frame.bitmap
                if (texAllocW == bmp.width && texAllocH == bmp.height) {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexture)
                    GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp)
                    GlUtil.checkGlError()
                } else {
                    GlUtil.setTexture(overlayTexture, bmp)
                    texAllocW = bmp.width
                    texAllocH = bmp.height
                }
                program.setFloatUniform("uOverlayScaleX", frame.width.toFloat() / bmp.width)
                program.setFloatUniform("uHasOverlay", 1f)
            } else {
                program.setFloatUniform("uOverlayScaleX", 1f)
                program.setFloatUniform("uHasOverlay", 0f)
            }
            program.setSamplerTexIdUniform("uOverlay", overlayTexture, 1)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            if (overlayTexture != -1) GlUtil.deleteTexture(overlayTexture)
            program.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }
}
