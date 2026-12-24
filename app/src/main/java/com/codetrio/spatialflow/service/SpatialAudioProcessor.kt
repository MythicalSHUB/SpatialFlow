package com.codetrio.spatialflow.service

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.codetrio.spatialflow.audio.dsp.PcmSampleCodec
import com.codetrio.spatialflow.audio.dsp.TpdfDither
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * High-fidelity 3D Spatial Audio Processor for SpatialFlow.
 *
 * Implements in-pipeline binaural soundstage expansion:
 * - Mid/Side spatial widening with balanced center imaging.
 * - 15 ms acoustic head-shadow delay line simulating interaural time difference (ITD).
 * - Single-pole low-pass cross-feed simulating interaural level difference (ILD) and pinna shadow.
 * - Dynamic 0.82f makeup attenuation preventing digital clipping on peak stereo masters.
 *
 * Operates directly inside ExoPlayer's audio processor chain, guaranteeing 100% reliable
 * spatialization across all headphones and Android devices without reliance on vendor OEM effects.
 */
@UnstableApi
class SpatialAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = false

    /** Stereo image widening factor. 1.0 = standard stereo, 2.1 = expanded 3D room without phase hollowing. */
    private val widthGain = 2.1f

    /** Makeup attenuation before the transparent peak limiter. */
    private val outputGain = 0.78f

    /** Cross-feed gain from the delayed, low-passed opposite channel. */
    private val crossfeedGain = 0.18f

    /** One-pole low-pass filter coefficient for cross-feed (computed per sample rate for ~3.5 kHz head shadow). */
    private var lowpassCoeff = 0.3f

    /** Stereo-linked peak limiter envelope state and time constants. */
    private var limiterEnv = 0f
    private var limiterAttackCoeff = 0.05f
    private var limiterReleaseCoeff = 0.0002f
    private var wasEnabled = false

    private var sampleRate: Int = 0
    private var channelCount: Int = 0
    private var encoding: Int = C.ENCODING_PCM_16BIT
    private val dither = TpdfDither(seed = 0x3D59_11B7)

    private var delayLeft = FloatArray(0)
    private var delayRight = FloatArray(0)
    private var delayIndex = 0
    private var lowpassLeft = 0f
    private var lowpassRight = 0f

    /**
     * Configures the spatial audio DSP parameters for [sampleRate] and [channelCount].
     */
    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        if (channelCount !in 1..2 || sampleRate <= 0) {
            delayLeft = FloatArray(0)
            delayRight = FloatArray(0)
            delayIndex = 0
            lowpassLeft = 0f
            lowpassRight = 0f
            limiterEnv = 0f
            return
        }
        val delaySamples = (sampleRate * DELAY_MS / 1000f)
            .roundToInt()
            .coerceAtLeast(1)
        if (delayLeft.size != delaySamples) {
            delayLeft = FloatArray(delaySamples)
            delayRight = FloatArray(delaySamples)
        }
        // Sample-rate-invariant DSP coefficients (~3.5 kHz head-shadow LPF, 0.5 ms limiter attack, 120 ms release)
        lowpassCoeff = (1.0 - exp(-2.0 * Math.PI * 3500.0 / sampleRate)).toFloat().coerceIn(0.05f, 0.9f)
        limiterAttackCoeff = (1.0 - exp(-1.0 / (sampleRate * 0.0005))).toFloat().coerceIn(0.001f, 1f)
        limiterReleaseCoeff = (1.0 - exp(-1.0 / (sampleRate * 0.120))).toFloat().coerceIn(0.00001f, 0.1f)
        onFlush()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Supports 16/24/32-bit int and Float32 PCM (Mono or Stereo) so Hi-Res tracks never silently drop 3D Spatial.
        if (!PcmSampleCodec.isSupportedEncoding(inputAudioFormat.encoding) || inputAudioFormat.channelCount !in 1..2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        encoding = inputAudioFormat.encoding
        configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return AudioProcessor.AudioFormat(inputAudioFormat.sampleRate, 2, inputAudioFormat.encoding)
    }

    override fun onFlush() {
        delayLeft.fill(0f)
        delayRight.fill(0f)
        delayIndex = 0
        lowpassLeft = 0f
        lowpassRight = 0f
        limiterEnv = 0f
    }

    override fun onReset() {
        delayLeft = FloatArray(0)
        delayRight = FloatArray(0)
        delayIndex = 0
        lowpassLeft = 0f
        lowpassRight = 0f
        limiterEnv = 0f
        wasEnabled = false
        channelCount = 0
        sampleRate = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val inEnc = inputAudioFormat.encoding
        val inCh = inputAudioFormat.channelCount
        val bytesPerSample = PcmSampleCodec.bytesPerSample(inEnc)
        val inputFrameSize = bytesPerSample * inCh
        if (inputFrameSize <= 0) return
        val frameCount = inputBuffer.remaining() / inputFrameSize
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(frameCount * bytesPerSample * 2)

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        if (!enabled) {
            if (wasEnabled) {
                onFlush()
                wasEnabled = false
            }
            if (inCh == 2) {
                outputBuffer.put(inputBuffer)
            } else {
                for (i in 0 until frameCount) {
                    val sample = PcmSampleCodec.readFloat(inputBuffer, inEnc)
                    PcmSampleCodec.writeFloat(outputBuffer, inEnc, sample)
                    PcmSampleCodec.writeFloat(outputBuffer, inEnc, sample)
                }
            }
            outputBuffer.flip()
            return
        }
        if (!wasEnabled) {
            onFlush()
            wasEnabled = true
        }

        val delaySize = delayLeft.size
        if (delaySize == 0) {
            if (inCh == 2) {
                outputBuffer.put(inputBuffer)
            } else {
                for (i in 0 until frameCount) {
                    val sample = PcmSampleCodec.readFloat(inputBuffer, inEnc)
                    PcmSampleCodec.writeFloat(outputBuffer, inEnc, sample)
                    PcmSampleCodec.writeFloat(outputBuffer, inEnc, sample)
                }
            }
            outputBuffer.flip()
            return
        }

        val dL = delayLeft
        val dR = delayRight
        var dIdx = delayIndex
        var lpL = lowpassLeft
        var lpR = lowpassRight
        var env = limiterEnv
        val lpCoeff = lowpassCoeff
        val atkCoeff = limiterAttackCoeff
        val relCoeff = limiterReleaseCoeff
        val applyDither = inEnc == C.ENCODING_PCM_16BIT

        for (i in 0 until frameCount) {
            val left = PcmSampleCodec.readFloat(inputBuffer, inEnc)
            val right = if (inCh == 2) PcmSampleCodec.readFloat(inputBuffer, inEnc) else left

            // Mid/Side stereo soundstage expansion
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * widthGain
            var widenedLeft = mid + side
            var widenedRight = mid - side

            // Cross-feed with acoustic head-shadow filter
            val delayedRight = dR[dIdx]
            val delayedLeft = dL[dIdx]
            lpL += lpCoeff * (delayedRight - lpL)
            lpR += lpCoeff * (delayedLeft - lpR)
            widenedLeft += lpL * crossfeedGain
            widenedRight += lpR * crossfeedGain

            dL[dIdx] = left
            dR[dIdx] = right
            dIdx++
            if (dIdx >= delaySize) dIdx = 0

            // Makeup gain + stereo-linked transparent peak limiter (prevents hard clipping on wide peaks)
            val preL = widenedLeft * outputGain
            val preR = widenedRight * outputGain
            val peak = max(abs(preL), abs(preR))
            env = if (peak > env) {
                env + atkCoeff * (peak - env)
            } else {
                env + relCoeff * (peak - env)
            }
            val limiterGain = if (env > LIMITER_THRESHOLD) LIMITER_THRESHOLD / env else 1.0f

            val limL = softLimit(preL * limiterGain)
            val limR = softLimit(preR * limiterGain)

            if (applyDither) {
                PcmSampleCodec.writeFloat(outputBuffer, inEnc, limL, dither.nextLsb().toFloat())
                PcmSampleCodec.writeFloat(outputBuffer, inEnc, limR, dither.nextLsb().toFloat())
            } else {
                PcmSampleCodec.writeFloat(outputBuffer, inEnc, limL)
                PcmSampleCodec.writeFloat(outputBuffer, inEnc, limR)
            }
        }

        delayIndex = dIdx
        lowpassLeft = lpL
        lowpassRight = lpR
        limiterEnv = env

        outputBuffer.flip()
    }

    /** Fast C1-smooth rational soft-knee ceiling above [SOFT_KNEE_START] (zero transcendental math). */
    private fun softLimit(sample: Float): Float {
        val absSample = abs(sample)
        if (absSample <= SOFT_KNEE_START) return sample
        val excess = absSample - SOFT_KNEE_START
        val headroom = 1.0f - SOFT_KNEE_START
        val compressed = SOFT_KNEE_START + headroom * (excess / (headroom + excess))
        return if (sample >= 0f) compressed else -compressed
    }

    private companion object {
        const val DELAY_MS = 15
        const val LIMITER_THRESHOLD = 0.90f
        const val SOFT_KNEE_START = 0.92f
    }
}
