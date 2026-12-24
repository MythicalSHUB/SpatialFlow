package com.codetrio.spatialflow.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class EqFilterType(val label: String, val shortLabel: String) {
    PEAKING("Peaking", "PK"),
    LOW_SHELF("Low Shelf", "LS"),
    HIGH_SHELF("High Shelf", "HS"),
    LOW_PASS("Low Pass", "LP"),
    HIGH_PASS("High Pass", "HP");

    companion object {
        fun fromCode(code: String): EqFilterType = when (code.uppercase()) {
            "LS", "LSC", "LOW_SHELF" -> LOW_SHELF
            "HS", "HSC", "HIGH_SHELF" -> HIGH_SHELF
            "LP", "LPQ", "LOW_PASS" -> LOW_PASS
            "HP", "HPQ", "HIGH_PASS" -> HIGH_PASS
            else -> PEAKING
        }
    }
}

/**
 * Normalized 64-bit RBJ biquad filter coefficients (a0 normalized to 1.0).
 */
data class BiquadCoeffs(
    val b0: Double = 1.0,
    val b1: Double = 0.0,
    val b2: Double = 0.0,
    val a1: Double = 0.0,
    val a2: Double = 0.0
) {
    /** Exact magnitude response in dB at [freqHz] for [sampleRate]. */
    fun magnitudeDbAt(freqHz: Double, sampleRate: Double): Double {
        if (sampleRate <= 0.0 || freqHz <= 0.0 || freqHz >= sampleRate * 0.499) return 0.0
        val w = 2.0 * PI * freqHz / sampleRate
        val cos1 = cos(w)
        val sin1 = sin(w)
        val cos2 = cos(2.0 * w)
        val sin2 = sin(2.0 * w)

        val numRe = b0 + b1 * cos1 + b2 * cos2
        val numIm = -(b1 * sin1 + b2 * sin2)
        val denRe = 1.0 + a1 * cos1 + a2 * cos2
        val denIm = -(a1 * sin1 + a2 * sin2)

        val numMagSq = numRe * numRe + numIm * numIm
        val denMagSq = max(denRe * denRe + denIm * denIm, 1e-18)
        val mag = sqrt(numMagSq / denMagSq)
        return 20.0 * log10(max(mag, 1e-9))
    }

    companion object {
        val IDENTITY = BiquadCoeffs(1.0, 0.0, 0.0, 0.0, 0.0)

        /**
         * Robert Bristow-Johnson Audio EQ Cookbook 64-bit coefficient generator.
         * Clamps frequency below Nyquist (`0.47 * sr`) and Q to safe stable bounds.
         */
        fun compute(
            type: EqFilterType,
            freqHz: Double,
            gainDb: Double,
            q: Double,
            sampleRate: Double
        ): BiquadCoeffs {
            if (sampleRate <= 1000.0) return IDENTITY
            val safeFreq = freqHz.coerceIn(10.0, sampleRate * 0.47)
            val safeQ = q.coerceIn(0.15, 18.0)
            val safeGain = gainDb.coerceIn(-24.0, 24.0)

            // Bypass peaking/shelf cleanly when gain is effectively 0 dB
            if ((type == EqFilterType.PEAKING || type == EqFilterType.LOW_SHELF || type == EqFilterType.HIGH_SHELF) &&
                kotlin.math.abs(safeGain) < 0.01
            ) {
                return IDENTITY
            }

            val a = 10.0.pow(safeGain / 40.0)
            val w0 = 2.0 * PI * safeFreq / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * safeQ)

            val b0: Double
            val b1: Double
            val b2: Double
            val a0: Double
            val a1: Double
            val a2: Double

            when (type) {
                EqFilterType.PEAKING -> {
                    b0 = 1.0 + alpha * a
                    b1 = -2.0 * cosW0
                    b2 = 1.0 - alpha * a
                    a0 = 1.0 + alpha / a
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha / a
                }
                EqFilterType.LOW_SHELF -> {
                    val sqrtA2Alpha = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + sqrtA2Alpha)
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - sqrtA2Alpha)
                    a0 = (a + 1.0) + (a - 1.0) * cosW0 + sqrtA2Alpha
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    a2 = (a + 1.0) + (a - 1.0) * cosW0 - sqrtA2Alpha
                }
                EqFilterType.HIGH_SHELF -> {
                    val sqrtA2Alpha = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + sqrtA2Alpha)
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - sqrtA2Alpha)
                    a0 = (a + 1.0) - (a - 1.0) * cosW0 + sqrtA2Alpha
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    a2 = (a + 1.0) - (a - 1.0) * cosW0 - sqrtA2Alpha
                }
                EqFilterType.LOW_PASS -> {
                    b0 = (1.0 - cosW0) * 0.5
                    b1 = 1.0 - cosW0
                    b2 = (1.0 - cosW0) * 0.5
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha
                }
                EqFilterType.HIGH_PASS -> {
                    b0 = (1.0 + cosW0) * 0.5
                    b1 = -(1.0 + cosW0)
                    b2 = (1.0 + cosW0) * 0.5
                    a0 = 1.0 + alpha
                    a1 = -2.0 * cosW0
                    a2 = 1.0 - alpha
                }
            }

            val invA0 = 1.0 / max(a0, 1e-18)
            return BiquadCoeffs(
                b0 = b0 * invA0,
                b1 = b1 * invA0,
                b2 = b2 * invA0,
                a1 = a1 * invA0,
                a2 = a2 * invA0
            )
        }
    }
}

/**
 * Stereo Direct-Form II Transposed 64-bit biquad filter cell with flush-to-zero subnormal
 * protection and zero heap allocations per sample.
 */
class StereoBiquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var z1L = 0.0
    private var z2L = 0.0
    private var z1R = 0.0
    private var z2R = 0.0

    fun setCoeffs(c: BiquadCoeffs) {
        b0 = c.b0
        b1 = c.b1
        b2 = c.b2
        a1 = c.a1
        a2 = c.a2
    }

    fun isIdentity(): Boolean = b0 == 1.0 && b1 == 0.0 && b2 == 0.0 && a1 == 0.0 && a2 == 0.0

    fun clearState() {
        z1L = 0.0
        z2L = 0.0
        z1R = 0.0
        z2R = 0.0
    }

    fun processLeft(x: Double): Double {
        val y = b0 * x + z1L
        var nz1 = b1 * x - a1 * y + z2L
        var nz2 = b2 * x - a2 * y
        if (kotlin.math.abs(nz1) < 1e-15) nz1 = 0.0
        if (kotlin.math.abs(nz2) < 1e-15) nz2 = 0.0
        z1L = nz1
        z2L = nz2
        return y
    }

    fun processRight(x: Double): Double {
        val y = b0 * x + z1R
        var nz1 = b1 * x - a1 * y + z2R
        var nz2 = b2 * x - a2 * y
        if (kotlin.math.abs(nz1) < 1e-15) nz1 = 0.0
        if (kotlin.math.abs(nz2) < 1e-15) nz2 = 0.0
        z1R = nz1
        z2R = nz2
        return y
    }
}
