package com.codetrio.spatialflow.audio.dsp

import androidx.media3.common.C
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Zero-allocation PCM codec supporting 16-bit, 24-bit packed LE, 32-bit int, and 32-bit Float.
 * Guarantees Hi-Res / Lossless streams retain native encoding end-to-end through DSP stages.
 */
object PcmSampleCodec {
    private const val SCALE_16 = 32768.0
    private const val MAX_16 = 32767.0
    private const val MIN_16 = -32768.0

    private const val SCALE_24 = 8388608.0
    private const val MAX_24 = 8388607.0
    private const val MIN_24 = -8388608.0

    private const val SCALE_32 = 2147483648.0
    private const val MAX_32 = 2147483647.0
    private const val MIN_32 = -2147483648.0

    fun isSupportedEncoding(encoding: Int): Boolean =
        encoding == C.ENCODING_PCM_16BIT ||
            encoding == C.ENCODING_PCM_24BIT ||
            encoding == C.ENCODING_PCM_32BIT ||
            encoding == C.ENCODING_PCM_FLOAT

    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 2
    }

    fun bitDepthOf(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
        else -> 16
    }

    fun encodingLabel(encoding: Int): String = when (encoding) {
        C.ENCODING_PCM_16BIT -> "16-bit PCM"
        C.ENCODING_PCM_24BIT -> "24-bit PCM"
        C.ENCODING_PCM_32BIT -> "32-bit PCM"
        C.ENCODING_PCM_FLOAT -> "32-bit Float"
        else -> "PCM"
    }

    fun readDouble(buffer: ByteBuffer, encoding: Int): Double = when (encoding) {
        C.ENCODING_PCM_16BIT -> buffer.short.toDouble() / SCALE_16
        C.ENCODING_PCM_24BIT -> {
            val b0 = buffer.get().toInt() and 0xFF
            val b1 = buffer.get().toInt() and 0xFF
            val b2 = buffer.get().toInt() and 0xFF
            val raw = (b2 shl 16) or (b1 shl 8) or b0
            val signed = if ((raw and 0x800000) != 0) raw or -0x1000000 else raw
            signed.toDouble() / SCALE_24
        }
        C.ENCODING_PCM_32BIT -> buffer.int.toDouble() / SCALE_32
        C.ENCODING_PCM_FLOAT -> {
            val f = buffer.float.toDouble()
            if (f.isFinite()) f else 0.0
        }
        else -> 0.0
    }

    fun writeDouble(buffer: ByteBuffer, encoding: Int, sample: Double, tpdfDitherLsb: Double = 0.0) {
        val safe = if (sample.isFinite()) sample else 0.0
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val q = (safe * SCALE_16 + tpdfDitherLsb).roundToInt().coerceIn(MIN_16.toInt(), MAX_16.toInt())
                buffer.putShort(q.toShort())
            }
            C.ENCODING_PCM_24BIT -> {
                val q = (safe * SCALE_24).coerceIn(MIN_24, MAX_24).roundToInt()
                buffer.put((q and 0xFF).toByte())
                buffer.put(((q shr 8) and 0xFF).toByte())
                buffer.put(((q shr 16) and 0xFF).toByte())
            }
            C.ENCODING_PCM_32BIT -> {
                val q = (safe * SCALE_32).coerceIn(MIN_32, MAX_32).toLong()
                buffer.putInt(q.toInt())
            }
            C.ENCODING_PCM_FLOAT -> {
                buffer.putFloat(safe.coerceIn(-1.0, 1.0).toFloat())
            }
        }
    }

    fun readFloat(buffer: ByteBuffer, encoding: Int): Float = readDouble(buffer, encoding).toFloat()

    fun writeFloat(buffer: ByteBuffer, encoding: Int, sample: Float, tpdfDitherLsb: Float = 0f) {
        writeDouble(buffer, encoding, sample.toDouble(), tpdfDitherLsb.toDouble())
    }
}

/**
 * Tiny lock-free xorshift32 TPDF dither generator (-1..+1 LSB triangular PDF)
 * used strictly when quantizing processed 64-bit audio back to 16-bit PCM.
 */
class TpdfDither(seed: Int = 0x5A17_3F29) {
    private var state = if (seed == 0) 0x13579BDF else seed

    private fun nextUniform(): Double {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        state = x
        return ((x.toLong() and 0xFFFF_FFFFL).toDouble() / 4294967295.0) - 0.5
    }

    /** Returns triangular dither in [-1.0, +1.0] LSB. */
    fun nextLsb(): Double = nextUniform() + nextUniform()
}
