package com.codetrio.spatialflow.ui.player.share.export

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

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

private const val SEPARABLE_BLUR_SHADER = """
precision mediump float;
uniform sampler2D uTexSampler;
uniform float uStepX;
uniform float uStepY;
uniform float uDimFactor;
varying vec2 vTexSamplingCoord;
void main() {
  vec2 step = vec2(uStepX, uStepY);
  vec4 sum = texture2D(uTexSampler, vTexSamplingCoord) * 0.1633;
  sum += (texture2D(uTexSampler, clamp(vTexSamplingCoord + step * 1.0, 0.0, 1.0)) +
          texture2D(uTexSampler, clamp(vTexSamplingCoord - step * 1.0, 0.0, 1.0))) * 0.1531;
  sum += (texture2D(uTexSampler, clamp(vTexSamplingCoord + step * 2.0, 0.0, 1.0)) +
          texture2D(uTexSampler, clamp(vTexSamplingCoord - step * 2.0, 0.0, 1.0))) * 0.1224;
  sum += (texture2D(uTexSampler, clamp(vTexSamplingCoord + step * 3.0, 0.0, 1.0)) +
          texture2D(uTexSampler, clamp(vTexSamplingCoord - step * 3.0, 0.0, 1.0))) * 0.0816;
  sum += (texture2D(uTexSampler, clamp(vTexSamplingCoord + step * 4.0, 0.0, 1.0)) +
          texture2D(uTexSampler, clamp(vTexSamplingCoord - step * 4.0, 0.0, 1.0))) * 0.0459;
  sum += (texture2D(uTexSampler, clamp(vTexSamplingCoord + step * 5.0, 0.0, 1.0)) +
          texture2D(uTexSampler, clamp(vTexSamplingCoord - step * 5.0, 0.0, 1.0))) * 0.0153;
  gl_FragColor = vec4(sum.rgb * uDimFactor, sum.a);
}
"""

@UnstableApi
internal class BackdropBlurPassEffect(
    private val horizontal: Boolean,
    private val stepPx: Float,
    private val dimFactor: Float = 1f,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        BackdropBlurPassProgram(horizontal, stepPx, dimFactor)
}

@OptIn(UnstableApi::class)
private class BackdropBlurPassProgram(
    private val horizontal: Boolean,
    private val stepPx: Float,
    private val dimFactor: Float,
) : BaseGlShaderProgram(false, 1) {
    private val program = createQuadProgram(SEPARABLE_BLUR_SHADER)
    private var texWidth = 1
    private var texHeight = 1

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texWidth = inputWidth.coerceAtLeast(1)
        texHeight = inputHeight.coerceAtLeast(1)
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatUniform("uStepX", if (horizontal) stepPx / texWidth.toFloat() else 0f)
            program.setFloatUniform("uStepY", if (horizontal) 0f else stepPx / texHeight.toFloat())
            program.setFloatUniform("uDimFactor", dimFactor)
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
internal class LyricsOverlayEffect(
    private val frameAt: (presentationTimeUs: Long) -> RenderedVideoFrame?,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        LyricsOverlayProgram(frameAt)
}

@UnstableApi
private fun createQuadProgram(fragmentShader: String): GlProgram =
    try {
        GlProgram(QUAD_VERTEX_SHADER, fragmentShader).apply {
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
