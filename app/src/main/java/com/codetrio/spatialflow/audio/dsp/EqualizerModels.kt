package com.codetrio.spatialflow.audio.dsp

enum class EqMode(val label: String) {
    GRAPHIC_10("10-Band"),
    GRAPHIC_20("20-Band"),
    PARAMETRIC("Parametric")
}

enum class ReplayGainMode(val label: String) {
    OFF("Off"),
    TRACK("Track"),
    ALBUM("Album")
}

enum class SmartVolumeStrength(val label: String, val maxBoostDb: Float, val targetLufs: Float) {
    SUBTLE("Subtle", 6f, -16f),
    BALANCED("Balanced", 10f, -14f),
    STRONG("Strong", 14f, -12f)
}

enum class CrossfeedPreset(val label: String, val cutoffHz: Double, val feedLevel: Double) {
    SUBTLE("Subtle", 720.0, 0.22),
    NATURAL("Natural", 650.0, 0.34),
    WIDE("Studio", 560.0, 0.44)
}

data class ParametricBand(
    val index: Int,
    val freqHz: Float,
    val gainDb: Float,
    val q: Float,
    val type: EqFilterType = EqFilterType.PEAKING,
    val enabled: Boolean = true
)

data class EqPreset(
    val id: String,
    val name: String,
    val mode: EqMode,
    val bands10: List<Float> = EqualizerDefaults.ZERO_10,
    val bands20: List<Float> = EqualizerDefaults.ZERO_20,
    val parametricBands: List<ParametricBand> = EqualizerDefaults.defaultParametricBands(),
    val preampDb: Float = 0f,
    val isCustom: Boolean = false
)

data class CompressorPreset(
    val id: String,
    val name: String,
    val thresholdDb: Float,
    val ratio: Float,
    val attackMs: Float,
    val releaseMs: Float,
    val makeupGainDb: Float,
    val kneeDb: Float = 6f
)

data class AutoEqBandSpec(
    val type: EqFilterType,
    val freqHz: Float,
    val gainDb: Float,
    val q: Float
)

data class AutoEqProfile(
    val id: String,
    val name: String,
    val brand: String,
    val formFactor: String, // "Over-Ear", "In-Ear", "Earbuds", "Generic"
    val preampDb: Float,
    val bands: List<AutoEqBandSpec>,
    val isImported: Boolean = false,
    val source: String = "",
    val rig: String = ""
)

/**
 * Lightweight searchable entry parsed from `jaakkopasanen/AutoEq` `results/INDEX.md`
 * before downloading the full `ParametricEQ.txt`.
 */
data class AutoEqCatalogEntry(
    val id: String,
    val name: String,
    val relativePath: String,
    val source: String,
    val rig: String,
    val formFactor: String,
    val searchKey: String,
    val sourceRank: Int
)

/**
 * Pure immutable snapshot pushed atomically to the audio engine (lock-free).
 */
data class EffectsSettingsState(
    val masterEnabled: Boolean = true,

    // Equalizer
    val isEqualizerEnabled: Boolean = false,
    val eqMode: EqMode = EqMode.GRAPHIC_10,
    val eqPreampDb: Float = 0f,
    val bands10: List<Float> = EqualizerDefaults.ZERO_10,
    val bands20: List<Float> = EqualizerDefaults.ZERO_20,
    val parametricBands: List<ParametricBand> = EqualizerDefaults.defaultParametricBands(),
    val activePresetId: String = "flat",
    val customPresets: List<EqPreset> = emptyList(),

    // AutoEQ Headphone Compensation
    val isAutoEqEnabled: Boolean = false,
    val autoEqProfileId: String? = null,
    val autoEqProfileName: String = "",
    val autoEqStrength: Float = 1.0f, // 0f..1.5f
    val autoEqBands: List<AutoEqBandSpec> = emptyList(),
    val autoEqPreampDb: Float = 0f,

    // Sound Enhancers
    val isDeepBassEnabled: Boolean = false,
    val deepBassLevel: Float = 0.55f,
    val isWarmEnabled: Boolean = false,
    val warmLevel: Float = 0.45f,
    val isBrightEnabled: Boolean = false,
    val brightLevel: Float = 0.40f,
    val isClearAudioEnabled: Boolean = false,
    val clearAudioLevel: Float = 0.45f,
    val isLoudnessEnabled: Boolean = false,
    val loudnessGainDb: Float = 4f,

    // Spatial & Headphones
    val isSpatialAudioEnabled: Boolean = false,
    val isCrossfeedEnabled: Boolean = false,
    val crossfeedPreset: CrossfeedPreset = CrossfeedPreset.NATURAL,
    val is8DEnabled: Boolean = false,
    val speed8D: Float = 0.15f,
    val reverb8D: Float = 0.12f,
    val isReverbEnabled: Boolean = false,
    val reverbPreset: Int = 1,
    val reverbIntensity: Float = 0.50f,

    // Dynamics & Volume
    val isCompressorEnabled: Boolean = false,
    val compressorThresholdDb: Float = -18f,
    val compressorRatio: Float = 3.0f,
    val compressorAttackMs: Float = 12f,
    val compressorReleaseMs: Float = 180f,
    val compressorMakeupDb: Float = 2.0f,
    val compressorKneeDb: Float = 6.0f,
    val isSmartVolumeEnabled: Boolean = false,
    val smartVolumeStrength: SmartVolumeStrength = SmartVolumeStrength.BALANCED,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Float = 0f,
    val replayGainUntaggedPreampDb: Float = -2f,
    val replayGainPreventClipping: Boolean = true,

    // Playback & Balance
    val isBalanceEnabled: Boolean = false,
    val balancePosition: Float = 0f, // -50f..+50f
    val isSpeedEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val isPitchMatched: Boolean = true
)

object EffectsLockPolicy {
    /**
     * Effects remain active on Speakers, Wired, Bluetooth, and USB Audio when Bit-Perfect is OFF.
     * Strictly locks DSP bypass + UI controls ONLY when BOTH USB DAC is connected and Bit-Perfect is ON.
     */
    fun isLockedByBitPerfect(isDacConnected: Boolean, isBitPerfectEnabled: Boolean): Boolean =
        isDacConnected && isBitPerfectEnabled
}

object EqualizerDefaults {
    val ISO_10_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val ISO_10_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val ISO_20_FREQS = floatArrayOf(
        25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 250f,
        400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f, 20000f
    )
    val ISO_20_LABELS = listOf(
        "25", "31", "40", "50", "63", "80", "100", "125", "160", "250",
        "400", "630", "1k", "1.6k", "2.5k", "4k", "6.3k", "10k", "16k", "20k"
    )

    val ZERO_10: List<Float> = List(10) { 0f }
    val ZERO_20: List<Float> = List(20) { 0f }

    fun defaultParametricBands(): List<ParametricBand> = listOf(
        ParametricBand(0, 32f, 0f, 0.71f, EqFilterType.LOW_SHELF),
        ParametricBand(1, 64f, 0f, 1.2f, EqFilterType.PEAKING),
        ParametricBand(2, 125f, 0f, 1.4f, EqFilterType.PEAKING),
        ParametricBand(3, 250f, 0f, 1.4f, EqFilterType.PEAKING),
        ParametricBand(4, 500f, 0f, 1.4f, EqFilterType.PEAKING),
        ParametricBand(5, 1000f, 0f, 1.4f, EqFilterType.PEAKING),
        ParametricBand(6, 2000f, 0f, 1.4f, EqFilterType.PEAKING),
        ParametricBand(7, 4000f, 0f, 1.4f, EqFilterType.PEAKING),
        ParametricBand(8, 8000f, 0f, 1.2f, EqFilterType.PEAKING),
        ParametricBand(9, 14000f, 0f, 0.71f, EqFilterType.HIGH_SHELF)
    )

    /** Expands a 10-band curve smoothly onto 20 ISO frequencies via log-frequency interpolation. */
    fun interpolate10To20(bands10: List<Float>): List<Float> {
        if (bands10.size < 10) return ZERO_20
        return List(ISO_20_FREQS.size) { i ->
            val targetLog = kotlin.math.ln(ISO_20_FREQS[i].toDouble())
            var lo = 0
            for (j in 0 until ISO_10_FREQS.size - 1) {
                if (targetLog >= kotlin.math.ln(ISO_10_FREQS[j].toDouble())) lo = j
            }
            val hi = (lo + 1).coerceAtMost(ISO_10_FREQS.lastIndex)
            val l0 = kotlin.math.ln(ISO_10_FREQS[lo].toDouble())
            val l1 = kotlin.math.ln(ISO_10_FREQS[hi].toDouble())
            val t = if (hi == lo || l1 <= l0) 0f else ((targetLog - l0) / (l1 - l0)).toFloat().coerceIn(0f, 1f)
            bands10[lo] + (bands10[hi] - bands10[lo]) * t
        }
    }

    val BuiltInPresets: List<EqPreset> = listOf(
        makePreset("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0f),
        // Optimized balanced tuning with punchy warmth, clear mids, and smooth treble air
        makePreset("balanced", "Balanced", listOf(3.8f, 3.2f, 1.0f, -0.5f, 0.5f, 1.0f, 1.8f, 2.5f, 3.0f, 2.5f), 2.0f),
        makePreset("boom_studio", "Boom Studio", listOf(6.0f, 5.0f, 2.5f, -0.5f, 0.0f, 1.5f, 2.5f, 3.5f, 4.5f, 4.0f), 1.5f),
        makePreset("bass_boost", "Bass Boost", listOf(6.5f, 5.5f, 3.5f, 1.0f, 0f, 0f, -0.5f, -1.0f, -1.0f, -1.5f), 0f),
        makePreset("vocal", "Vocal Clarity", listOf(-2.0f, -1.5f, -1.0f, 0.5f, 2.5f, 4.0f, 3.5f, 2.0f, 0.5f, -0.5f), 1.0f),
        makePreset("treble_sparkle", "Bright Air", listOf(-1.0f, -0.5f, 0f, 0f, 0.5f, 1.5f, 3.0f, 4.5f, 5.5f, 6.0f), 0f),
        makePreset("warm_analog", "Warm Analog", listOf(3.0f, 3.5f, 2.5f, 1.5f, 0.5f, -0.5f, -1.0f, -1.5f, -2.0f, -2.5f), 1.0f),
        makePreset("electronic", "Electronic", listOf(5.0f, 4.0f, 1.5f, -1.0f, -1.5f, 0.5f, 2.0f, 3.5f, 4.5f, 3.5f), 0f),
        makePreset("hip_hop", "Hip-Hop", listOf(5.5f, 4.5f, 2.0f, 0.5f, -1.0f, 0.0f, 1.5f, 2.5f, 3.0f, 2.0f), 0.5f),
        makePreset("acoustic", "Acoustic", listOf(2.0f, 1.5f, 1.0f, 0.5f, 1.0f, 1.5f, 2.5f, 2.0f, 2.5f, 2.0f), 0.5f),
        makePreset("rock", "Rock", listOf(4.0f, 3.0f, 1.0f, -1.5f, -1.0f, 1.0f, 2.5f, 3.5f, 3.5f, 3.0f), 0f),
        makePreset("jazz", "Jazz", listOf(2.5f, 1.5f, 0.5f, 1.0f, -0.5f, -0.5f, 0.5f, 1.5f, 2.5f, 3.0f), 0.5f),
        makePreset("late_night", "Late Night", listOf(3.5f, 2.5f, 1.0f, 0.0f, -0.5f, 0.0f, 1.0f, 1.5f, 2.0f, 2.5f), 1.0f)
    )

    val CompressorPresets: List<CompressorPreset> = listOf(
        CompressorPreset("glue", "Gentle Glue", thresholdDb = -16f, ratio = 2.0f, attackMs = 20f, releaseMs = 220f, makeupGainDb = 1.5f, kneeDb = 8f),
        CompressorPreset("punchy", "Punchy Boom", thresholdDb = -20f, ratio = 3.5f, attackMs = 15f, releaseMs = 140f, makeupGainDb = 3.5f, kneeDb = 6f),
        CompressorPreset("night", "Late Night", thresholdDb = -26f, ratio = 5.0f, attackMs = 8f, releaseMs = 280f, makeupGainDb = 6.0f, kneeDb = 10f),
        CompressorPreset("vocal_pod", "Broadcast", thresholdDb = -22f, ratio = 4.0f, attackMs = 5f, releaseMs = 120f, makeupGainDb = 4.5f, kneeDb = 4f)
    )

    private fun makePreset(id: String, name: String, b10: List<Float>, preampDb: Float): EqPreset {
        val peq = defaultParametricBands().mapIndexed { i, base ->
            base.copy(gainDb = b10.getOrElse(i) { 0f })
        }
        return EqPreset(
            id = id,
            name = name,
            mode = EqMode.GRAPHIC_10,
            bands10 = b10,
            bands20 = interpolate10To20(b10),
            parametricBands = peq,
            preampDb = preampDb,
            isCustom = false
        )
    }

    /** Computes exact combined dB response across [freqsHz] into caller-owned [outDb] (zero GC). */
    fun computeTotalCurveDb(
        settings: EffectsSettingsState,
        sampleRate: Double,
        freqsHz: FloatArray,
        outDb: FloatArray,
        scratchCoeffs: MutableList<BiquadCoeffs> = ArrayList(32)
    ) {
        scratchCoeffs.clear()
        if (settings.isEqualizerEnabled) {
            when (settings.eqMode) {
                EqMode.GRAPHIC_10 -> {
                    for (i in ISO_10_FREQS.indices) {
                        val g = settings.bands10.getOrElse(i) { 0f }
                        if (kotlin.math.abs(g) > 0.01f) {
                            val t = when (i) {
                                0 -> EqFilterType.LOW_SHELF
                                ISO_10_FREQS.lastIndex -> EqFilterType.HIGH_SHELF
                                else -> EqFilterType.PEAKING
                            }
                            val q = if (t == EqFilterType.PEAKING) 1.41 else 0.707
                            scratchCoeffs.add(BiquadCoeffs.compute(t, ISO_10_FREQS[i].toDouble(), g.toDouble(), q, sampleRate))
                        }
                    }
                }
                EqMode.GRAPHIC_20 -> {
                    for (i in ISO_20_FREQS.indices) {
                        val g = settings.bands20.getOrElse(i) { 0f }
                        if (kotlin.math.abs(g) > 0.01f) {
                            val t = when (i) {
                                0 -> EqFilterType.LOW_SHELF
                                ISO_20_FREQS.lastIndex -> EqFilterType.HIGH_SHELF
                                else -> EqFilterType.PEAKING
                            }
                            val q = if (t == EqFilterType.PEAKING) 2.8 else 0.707
                            scratchCoeffs.add(BiquadCoeffs.compute(t, ISO_20_FREQS[i].toDouble(), g.toDouble(), q, sampleRate))
                        }
                    }
                }
                EqMode.PARAMETRIC -> {
                    for (i in settings.parametricBands.indices) {
                        val band = settings.parametricBands[i]
                        if (band.enabled && (kotlin.math.abs(band.gainDb) > 0.01f || band.type == EqFilterType.LOW_PASS || band.type == EqFilterType.HIGH_PASS)) {
                            scratchCoeffs.add(BiquadCoeffs.compute(band.type, band.freqHz.toDouble(), band.gainDb.toDouble(), band.q.toDouble(), sampleRate))
                        }
                    }
                }
            }
        }
        if (settings.isAutoEqEnabled && settings.autoEqBands.isNotEmpty() && settings.autoEqStrength > 0.01f) {
            val s = settings.autoEqStrength.toDouble()
            for (i in settings.autoEqBands.indices) {
                val b = settings.autoEqBands[i]
                scratchCoeffs.add(BiquadCoeffs.compute(b.type, b.freqHz.toDouble(), b.gainDb * s, b.q.toDouble(), sampleRate))
            }
        }
        val basePreamp = if (settings.isEqualizerEnabled) settings.eqPreampDb else 0f
        val autoEqPre = if (settings.isAutoEqEnabled) settings.autoEqPreampDb * settings.autoEqStrength else 0f
        val count = minOf(freqsHz.size, outDb.size)
        for (i in 0 until count) {
            val f = freqsHz[i].toDouble()
            var sumDb = (basePreamp + autoEqPre).toDouble()
            for (j in scratchCoeffs.indices) {
                sumDb += scratchCoeffs[j].magnitudeDbAt(f, sampleRate)
            }
            outDb[i] = sumDb.toFloat().coerceIn(-18f, 18f)
        }
    }
}
