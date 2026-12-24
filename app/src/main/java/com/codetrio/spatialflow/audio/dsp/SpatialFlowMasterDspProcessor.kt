package com.codetrio.spatialflow.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * SpatialFlow Universal 64-bit Studio Master DSP Processor.
 *
 * Replaces flaky Android OEM `Equalizer` / `BassBoost` / `LoudnessEnhancer` session effects
 * with an in-pipeline, zero-allocation, lock-free processor supporting `16-bit`, `24-bit` packed,
 * `32-bit` int, and `32-bit Float` PCM at ANY sample rate (`44.1 kHz - 384 kHz`), Mono or Stereo.
 *
 * Signal flow (exact input bit-depth & sample rate preserved downstream):
 * 1. Input Gain Staging (ReplayGain/LUFS positive+negative gain + Preamp + Smart Volume AGC)
 * 2. AutoEQ Headphone Compensation Cascade (up to 12 biquads)
 * 3. Equalizer Cascade (`10-band ISO` / `20-band ISO` / `10-band Parametric`)
 * 4. Tonal Shapers (`Deep Bass`, `Warm Audio`, `Bright Audio`, `Clear Audio`, `Loudness ISO-226`)
 * 5. Headphone Optimization (Meier/Bauer Crossfeed) + Native-depth Stereo L/R Balance
 * 6. Sample-accurate Track Fade-In / Fade-Out Envelope
 * 7. Stereo-linked Feed-Forward Dynamic Compressor + Transparent Soft-Knee Peak Limiter (`-0.2 dBFS`)
 */
@UnstableApi
class SpatialFlowMasterDspProcessor(
    private val publishMeters: Boolean = true
) : BaseAudioProcessor() {

    @Volatile var isDspBypassed: Boolean = false
    @Volatile private var pendingSettings: EffectsSettingsState = EffectsSettingsState()
    @Volatile private var settingsVersion: Int = 1
    private var appliedVersion: Int = 0

    // Positive or negative dB gain from ReplayGain tags or LUFS analyzer
    @Volatile private var trackGainDb: Float = 0f
    private var lastAppliedTrackGainDb: Float = 0f

    fun setTrackGainDb(gainDb: Float) {
        val clamped = gainDb.coerceIn(-24f, 24f)
        if (trackGainDb != clamped) {
            trackGainDb = clamped
            settingsVersion++
        }
    }

    // Track fade-in/out removed (handled by existing Crossfade / AutoMix / TransportTransitions)

    private var activeSettings: EffectsSettingsState = EffectsSettingsState()
    private var sampleRate: Int = 44100
    private var channelCount: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT

    // Pre-allocated DSP filter banks (zero allocations on audio thread)
    private val autoEqFilters = Array(MAX_AUTOEQ_BANDS) { StereoBiquad() }
    private var autoEqActiveCount = 0
    private val eqFilters = Array(MAX_EQ_BANDS) { StereoBiquad() }
    private var eqActiveCount = 0

    // Tonal shaper filters
    private val bassHpf = StereoBiquad()
    private val bassShelf = StereoBiquad()
    private val bassDeMud = StereoBiquad()
    private val warmShelf = StereoBiquad()
    private val brightShelf = StereoBiquad()
    private val clearDeMud = StereoBiquad()
    private val clearPresence = StereoBiquad()
    private val loudnessLowShelf = StereoBiquad()
    private val loudnessHighShelf = StereoBiquad()

    // Meier/Bauer crossfeed state
    private var cfDelayL = DoubleArray(32)
    private var cfDelayR = DoubleArray(32)
    private var cfDelaySize = 12
    private var cfDelayIdx = 0
    private var cfLpL = 0.0
    private var cfLpR = 0.0
    private var cfLpCoeff = 0.09
    private var cfFeed = 0.34

    // Dynamic state: Smart Volume AGC, Compressor, Limiter, Sub-harmonic envelope
    private var smartRmsSq = 0.0001
    private var smartGainLinear = 1.0
    private var smartAtkCoeff = 0.00005
    private var smartRelCoeff = 0.00001

    private var compEnv = 0.0
    private var compAtkCoeff = 0.002
    private var compRelCoeff = 0.0002

    private var limEnv = 0.0
    private var limAtkCoeff = 0.008
    private var limRelCoeff = 0.0004

    // Smoothed linear gains (prevents clicks when toggling/dragging sliders)
    private var smoothPreamp = 1.0
    private var targetPreamp = 1.0
    private var smoothBalL = 1.0
    private var smoothBalR = 1.0
    private var targetBalL = 1.0
    private var targetBalR = 1.0
    private var subLpL = 0.0
    private var subLpR = 0.0
    private var subLpCoeff = 0.02

    private val dither = TpdfDither()
    private var meterCounter = 0
    private var meterMaxPeak = 0.0
    private var meterMaxGrDb = 0f

    fun updateSettings(state: EffectsSettingsState) {
        pendingSettings = state
        settingsVersion++
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!PcmSampleCodec.isSupportedEncoding(inputAudioFormat.encoding) || inputAudioFormat.channelCount !in 1..2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = if (inputAudioFormat.sampleRate > 0) inputAudioFormat.sampleRate else 44100
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding

        // Size crossfeed delay (~0.28 ms ITD) for active sample rate
        cfDelaySize = ((sampleRate * 0.00028).toInt()).coerceIn(4, 256)
        if (cfDelayL.size < cfDelaySize) {
            cfDelayL = DoubleArray(cfDelaySize)
            cfDelayR = DoubleArray(cfDelaySize)
        }
        cfDelayIdx = 0

        if (publishMeters) {
            EffectsLiveMeters.pipelineSampleRateHz = sampleRate
            EffectsLiveMeters.pipelineBitDepth = PcmSampleCodec.bitDepthOf(encoding)
            EffectsLiveMeters.pipelineEncodingLabel = PcmSampleCodec.encodingLabel(encoding)
            EffectsLiveMeters.pipelineChannels = channelCount
        }

        recomputeFilters(pendingSettings)
        appliedVersion = settingsVersion
        onFlush()
        // Always return exact inputAudioFormat so 24-bit/32-bit/Float32 stay untouched!
        return inputAudioFormat
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        for (i in autoEqFilters.indices) autoEqFilters[i].clearState()
        for (i in eqFilters.indices) eqFilters[i].clearState()
        bassHpf.clearState(); bassShelf.clearState(); bassDeMud.clearState()
        warmShelf.clearState(); brightShelf.clearState()
        clearDeMud.clearState(); clearPresence.clearState()
        loudnessLowShelf.clearState(); loudnessHighShelf.clearState()
        cfDelayL.fill(0.0); cfDelayR.fill(0.0); cfDelayIdx = 0; cfLpL = 0.0; cfLpR = 0.0
        subLpL = 0.0; subLpR = 0.0
        compEnv = 0.0; limEnv = 0.0
        smartRmsSq = 0.0001; smartGainLinear = 1.0
    }

    override fun onReset() {
        onFlush()
        if (publishMeters) EffectsLiveMeters.resetMeters()
    }

    private fun recomputeFilters(s: EffectsSettingsState) {
        activeSettings = s
        val sr = sampleRate.toDouble().coerceAtLeast(8000.0)

        // 1. Preamp (EQ preamp + AutoEQ preamp + track ReplayGain/LUFS + Loudness makeup)
        lastAppliedTrackGainDb = trackGainDb
        var totalPreampDb = lastAppliedTrackGainDb.toDouble()
        if (s.isEqualizerEnabled) totalPreampDb += s.eqPreampDb.toDouble()
        if (s.isAutoEqEnabled) totalPreampDb += (s.autoEqPreampDb * s.autoEqStrength).toDouble()
        if (s.isLoudnessEnabled) totalPreampDb += s.loudnessGainDb.toDouble().coerceIn(0.0, 12.0) * 0.65
        targetPreamp = dbToLinear(totalPreampDb.coerceIn(-24.0, 24.0))

        // 2. Balance
        if (s.isBalanceEnabled) {
            val pan = (s.balancePosition / 50.0).coerceIn(-1.0, 1.0)
            targetBalL = if (pan > 0.0) 1.0 - pan else 1.0
            targetBalR = if (pan < 0.0) 1.0 + pan else 1.0
        } else {
            targetBalL = 1.0
            targetBalR = 1.0
        }

        // 3. AutoEQ cascade
        autoEqActiveCount = 0
        if (s.isAutoEqEnabled && s.autoEqBands.isNotEmpty() && s.autoEqStrength > 0.01f) {
            val count = minOf(s.autoEqBands.size, MAX_AUTOEQ_BANDS)
            for (i in 0 until count) {
                val b = s.autoEqBands[i]
                autoEqFilters[i].setCoeffs(
                    BiquadCoeffs.compute(b.type, b.freqHz.toDouble(), b.gainDb * s.autoEqStrength.toDouble(), b.q.toDouble(), sr)
                )
            }
            autoEqActiveCount = count
        }

        // 4. Equalizer cascade
        eqActiveCount = 0
        if (s.isEqualizerEnabled) {
            when (s.eqMode) {
                EqMode.GRAPHIC_10 -> {
                    val count = EqualizerDefaults.ISO_10_FREQS.size
                    for (i in 0 until count) {
                        val gain = s.bands10.getOrElse(i) { 0f }.toDouble()
                        val type = when (i) {
                            0 -> EqFilterType.LOW_SHELF
                            count - 1 -> EqFilterType.HIGH_SHELF
                            else -> EqFilterType.PEAKING
                        }
                        val q = if (type == EqFilterType.PEAKING) 1.41 else 0.707
                        eqFilters[i].setCoeffs(BiquadCoeffs.compute(type, EqualizerDefaults.ISO_10_FREQS[i].toDouble(), gain, q, sr))
                    }
                    eqActiveCount = count
                }
                EqMode.GRAPHIC_20 -> {
                    val count = EqualizerDefaults.ISO_20_FREQS.size
                    for (i in 0 until count) {
                        val gain = s.bands20.getOrElse(i) { 0f }.toDouble()
                        val type = when (i) {
                            0 -> EqFilterType.LOW_SHELF
                            count - 1 -> EqFilterType.HIGH_SHELF
                            else -> EqFilterType.PEAKING
                        }
                        val q = if (type == EqFilterType.PEAKING) 2.8 else 0.707
                        eqFilters[i].setCoeffs(BiquadCoeffs.compute(type, EqualizerDefaults.ISO_20_FREQS[i].toDouble(), gain, q, sr))
                    }
                    eqActiveCount = count
                }
                EqMode.PARAMETRIC -> {
                    var written = 0
                    for (i in s.parametricBands.indices) {
                        if (written >= MAX_EQ_BANDS) break
                        val b = s.parametricBands[i]
                        if (b.enabled) {
                            eqFilters[written].setCoeffs(
                                BiquadCoeffs.compute(b.type, b.freqHz.toDouble(), b.gainDb.toDouble(), b.q.toDouble(), sr)
                            )
                            written++
                        }
                    }
                    eqActiveCount = written
                }
            }
        }

        // 5. Tonal Shapers
        val dbAmt = if (s.isDeepBassEnabled) s.deepBassLevel.coerceIn(0f, 1f).toDouble() else 0.0
        bassHpf.setCoeffs(if (dbAmt > 0.01) BiquadCoeffs.compute(EqFilterType.HIGH_PASS, 28.0, 0.0, 0.707, sr) else BiquadCoeffs.IDENTITY)
        bassShelf.setCoeffs(if (dbAmt > 0.01) BiquadCoeffs.compute(EqFilterType.LOW_SHELF, 68.0, dbAmt * 7.5, 0.75, sr) else BiquadCoeffs.IDENTITY)
        bassDeMud.setCoeffs(if (dbAmt > 0.01) BiquadCoeffs.compute(EqFilterType.PEAKING, 130.0, -dbAmt * 1.4, 1.8, sr) else BiquadCoeffs.IDENTITY)
        subLpCoeff = (1.0 - exp(-2.0 * Math.PI * 95.0 / sr)).coerceIn(0.002, 0.35)

        val warmAmt = if (s.isWarmEnabled) s.warmLevel.coerceIn(0f, 1f).toDouble() else 0.0
        warmShelf.setCoeffs(if (warmAmt > 0.01) BiquadCoeffs.compute(EqFilterType.LOW_SHELF, 210.0, warmAmt * 4.5, 0.65, sr) else BiquadCoeffs.IDENTITY)

        val brightAmt = if (s.isBrightEnabled) s.brightLevel.coerceIn(0f, 1f).toDouble() else 0.0
        brightShelf.setCoeffs(if (brightAmt > 0.01) BiquadCoeffs.compute(EqFilterType.HIGH_SHELF, 8500.0, brightAmt * 5.8, 0.71, sr) else BiquadCoeffs.IDENTITY)

        val clearAmt = if (s.isClearAudioEnabled) s.clearAudioLevel.coerceIn(0f, 1f).toDouble() else 0.0
        clearDeMud.setCoeffs(if (clearAmt > 0.01) BiquadCoeffs.compute(EqFilterType.PEAKING, 280.0, -clearAmt * 3.0, 1.4, sr) else BiquadCoeffs.IDENTITY)
        clearPresence.setCoeffs(if (clearAmt > 0.01) BiquadCoeffs.compute(EqFilterType.PEAKING, 2800.0, clearAmt * 4.5, 1.25, sr) else BiquadCoeffs.IDENTITY)

        val loudAmt = if (s.isLoudnessEnabled) (s.loudnessGainDb.coerceIn(0f, 12f) / 12.0) else 0.0
        loudnessLowShelf.setCoeffs(if (loudAmt > 0.01) BiquadCoeffs.compute(EqFilterType.LOW_SHELF, 58.0, loudAmt * 3.8, 0.71, sr) else BiquadCoeffs.IDENTITY)
        loudnessHighShelf.setCoeffs(if (loudAmt > 0.01) BiquadCoeffs.compute(EqFilterType.HIGH_SHELF, 10000.0, loudAmt * 2.8, 0.71, sr) else BiquadCoeffs.IDENTITY)

        // 6. Crossfeed
        cfLpCoeff = (1.0 - exp(-2.0 * Math.PI * s.crossfeedPreset.cutoffHz / sr)).coerceIn(0.01, 0.6)
        cfFeed = s.crossfeedPreset.feedLevel

        // 7. Time constants (Sample-rate invariant)
        smartAtkCoeff = 1.0 - exp(-1.0 / (sr * 0.45))
        smartRelCoeff = 1.0 - exp(-1.0 / (sr * 2.2))
        compAtkCoeff = 1.0 - exp(-1.0 / (sr * (s.compressorAttackMs.coerceIn(1f, 150f) / 1000.0)))
        compRelCoeff = 1.0 - exp(-1.0 / (sr * (s.compressorReleaseMs.coerceIn(20f, 1200f) / 1000.0)))
        limAtkCoeff = 1.0 - exp(-1.0 / (sr * 0.0025))
        limRelCoeff = 1.0 - exp(-1.0 / (sr * 0.085))
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val remaining = inputBuffer.remaining()

        if (isDspBypassed) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val currentVer = settingsVersion
        if (currentVer != appliedVersion || trackGainDb != lastAppliedTrackGainDb) {
            recomputeFilters(pendingSettings)
            appliedVersion = currentVer
        }

        val s = activeSettings
        val anyToneActive = s.masterEnabled && (
            s.isEqualizerEnabled || s.isAutoEqEnabled || s.isDeepBassEnabled ||
                s.isWarmEnabled || s.isBrightEnabled || s.isClearAudioEnabled ||
                s.isLoudnessEnabled || s.isCrossfeedEnabled || s.isBalanceEnabled ||
                s.isCompressorEnabled || s.isSmartVolumeEnabled || abs(trackGainDb) > 0.05f
            )

        // Straight zero-DSP copy when master is off or nothing is active
        if (!anyToneActive) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(remaining)
        out.order(ByteOrder.nativeOrder())

        val bps = PcmSampleCodec.bytesPerSample(encoding)
        val frameSize = bps * channelCount
        val frameCount = remaining / frameSize
        val isStereo = channelCount == 2

        val doBass = s.masterEnabled && s.isDeepBassEnabled && s.deepBassLevel > 0.01f
        val bassHarmonicAmt = if (doBass) s.deepBassLevel * 0.16 else 0.0
        val doWarm = s.masterEnabled && s.isWarmEnabled && s.warmLevel > 0.01f
        val warmDrive = if (doWarm) 1.0 + s.warmLevel * 0.95 else 1.0
        val warmMix = if (doWarm) s.warmLevel * 0.35 else 0.0
        val doBright = s.masterEnabled && s.isBrightEnabled && s.brightLevel > 0.01f
        val doClear = s.masterEnabled && s.isClearAudioEnabled && s.clearAudioLevel > 0.01f
        val doLoudness = s.masterEnabled && s.isLoudnessEnabled && s.loudnessGainDb > 0.05f
        val doCrossfeed = s.masterEnabled && s.isCrossfeedEnabled && isStereo
        val doSmart = s.masterEnabled && s.isSmartVolumeEnabled
        val doComp = s.masterEnabled && s.isCompressorEnabled

        val smartTargetLin = dbToLinear(s.smartVolumeStrength.targetLufs.toDouble())
        val smartMaxBoostLin = dbToLinear(s.smartVolumeStrength.maxBoostDb.toDouble())
        val compThreshDb = s.compressorThresholdDb.toDouble().coerceIn(-48.0, 0.0)
        val compRatio = s.compressorRatio.toDouble().coerceIn(1.0, 20.0)
        val compKneeDb = s.compressorKneeDb.toDouble().coerceIn(0.0, 20.0)
        val compMakeupLin = dbToLinear(s.compressorMakeupDb.toDouble().coerceIn(0.0, 24.0))
        val paramSmooth = 0.004

        for (f in 0 until frameCount) {
            var left = PcmSampleCodec.readDouble(inputBuffer, encoding)
            var right = if (isStereo) PcmSampleCodec.readDouble(inputBuffer, encoding) else left

            // Parameter smoothing (click-free live slider updates)
            smoothPreamp += (targetPreamp - smoothPreamp) * paramSmooth
            smoothBalL += (targetBalL - smoothBalL) * paramSmooth
            smoothBalR += (targetBalR - smoothBalR) * paramSmooth

            left *= smoothPreamp
            right *= smoothPreamp

            // 1. Smart Volume (slow silence-gated RMS AGC)
            if (doSmart) {
                val energy = 0.5 * (left * left + right * right)
                if (energy > 1e-6) { // Ignore near-silence so background hiss never pumps
                    val c = if (energy > smartRmsSq) smartAtkCoeff else smartRelCoeff
                    smartRmsSq += c * (energy - smartRmsSq)
                    val curRms = kotlin.math.sqrt(max(smartRmsSq, 1e-8))
                    val desiredGain = (smartTargetLin / curRms).coerceIn(0.25, smartMaxBoostLin)
                    smartGainLinear += smartAtkCoeff * (desiredGain - smartGainLinear)
                }
                left *= smartGainLinear
                right *= smartGainLinear
            } else {
                smartGainLinear = 1.0
            }

            // 2. AutoEQ Headphone Compensation
            for (i in 0 until autoEqActiveCount) {
                val cell = autoEqFilters[i]
                if (!cell.isIdentity()) {
                    left = cell.processLeft(left)
                    right = cell.processRight(right)
                }
            }

            // 3. Graphic 10/20-Band or Parametric EQ
            for (i in 0 until eqActiveCount) {
                val cell = eqFilters[i]
                if (!cell.isIdentity()) {
                    left = cell.processLeft(left)
                    right = cell.processRight(right)
                }
            }

            // 4. Tonal Shapers
            if (doBass) {
                left = bassHpf.processLeft(left)
                right = bassHpf.processRight(right)
                left = bassShelf.processLeft(left)
                right = bassShelf.processRight(right)
                left = bassDeMud.processLeft(left)
                right = bassDeMud.processRight(right)
                // Clean sub-harmonic punch generator (low-pass isolated harmonics)
                subLpL += subLpCoeff * (left - subLpL)
                subLpR += subLpCoeff * (right - subLpR)
                left += tanh(subLpL * 2.2) * bassHarmonicAmt
                right += tanh(subLpR * 2.2) * bassHarmonicAmt
            }
            if (doWarm) {
                left = warmShelf.processLeft(left)
                right = warmShelf.processRight(right)
                val satL = tanh(left * warmDrive) / warmDrive
                val satR = tanh(right * warmDrive) / warmDrive
                left = left * (1.0 - warmMix) + satL * warmMix
                right = right * (1.0 - warmMix) + satR * warmMix
            }
            if (doBright) {
                left = brightShelf.processLeft(left)
                right = brightShelf.processRight(right)
            }
            if (doClear) {
                left = clearDeMud.processLeft(left)
                right = clearDeMud.processRight(right)
                left = clearPresence.processLeft(left)
                right = clearPresence.processRight(right)
            }
            if (doLoudness) {
                left = loudnessLowShelf.processLeft(left)
                right = loudnessLowShelf.processRight(right)
                left = loudnessHighShelf.processLeft(left)
                right = loudnessHighShelf.processRight(right)
            }

            // 5. Headphone Crossfeed (Meier/Bauer delayed low-pass bleed)
            if (doCrossfeed) {
                val delR = cfDelayR[cfDelayIdx]
                val delL = cfDelayL[cfDelayIdx]
                cfDelayL[cfDelayIdx] = left
                cfDelayR[cfDelayIdx] = right
                cfDelayIdx++
                if (cfDelayIdx >= cfDelaySize) cfDelayIdx = 0

                cfLpL += cfLpCoeff * (delR - cfLpL)
                cfLpR += cfLpCoeff * (delL - cfLpR)
                val direct = 1.0 - cfFeed * 0.45
                left = left * direct + cfLpL * cfFeed
                right = right * direct + cfLpR * cfFeed
            }

            // 6. Native-depth Stereo L/R Balance
            if (isStereo) {
                left *= smoothBalL
                right *= smoothBalR
            }

            // 7. Dynamic Compressor (stereo-linked soft-knee feed-forward)
            var frameGrDb = 0f
            if (doComp) {
                val peak = max(abs(left), abs(right))
                val c = if (peak > compEnv) compAtkCoeff else compRelCoeff
                compEnv += c * (peak - compEnv)
                val envDb = 20.0 * log10(max(compEnv, 1e-6))
                val overDb = envDb - compThreshDb
                val gainReductionDb = when {
                    compKneeDb > 0.0 && 2.0 * overDb < -compKneeDb -> 0.0
                    compKneeDb > 0.0 && 2.0 * abs(overDb) <= compKneeDb -> {
                        val x = overDb + compKneeDb * 0.5
                        (1.0 / compRatio - 1.0) * (x * x) / (2.0 * compKneeDb)
                    }
                    overDb > 0.0 -> overDb * (1.0 / compRatio - 1.0)
                    else -> 0.0
                }
                val compGain = dbToLinear(gainReductionDb) * compMakeupLin
                left *= compGain
                right *= compGain
                frameGrDb = (-gainReductionDb).toFloat()
            }

            // 8. Transparent Peak Limiter (-0.2 dBFS ceiling, guarantees zero digital clipping!)
            val outPeak = max(abs(left), abs(right))
            val limCoeff = if (outPeak > limEnv) limAtkCoeff else limRelCoeff
            limEnv += limCoeff * (outPeak - limEnv)
            if (limEnv > LIMITER_CEILING) {
                val limGain = LIMITER_CEILING / limEnv
                left *= limGain
                right *= limGain
            }
            left = softClipSafety(left)
            right = softClipSafety(right)

            // Write back preserving exact input PCM encoding
            val tpdf = if (encoding == C.ENCODING_PCM_16BIT) dither.nextLsb() else 0.0
            PcmSampleCodec.writeDouble(out, encoding, left, tpdf)
            if (isStereo) {
                val tpdfR = if (encoding == C.ENCODING_PCM_16BIT) dither.nextLsb() else 0.0
                PcmSampleCodec.writeDouble(out, encoding, right, tpdfR)
            }

            if (publishMeters) {
                if (outPeak > meterMaxPeak) meterMaxPeak = outPeak
                if (frameGrDb > meterMaxGrDb) meterMaxGrDb = frameGrDb
                meterCounter++
                if (meterCounter >= 1024) {
                    EffectsLiveMeters.outputPeakDb = (20.0 * log10(max(meterMaxPeak, 1e-4))).toFloat().coerceIn(-60f, 0f)
                    EffectsLiveMeters.gainReductionDb = meterMaxGrDb.coerceIn(0f, 24f)
                    EffectsLiveMeters.smartVolumeGainDb = if (doSmart) (20.0 * log10(max(smartGainLinear, 0.01))).toFloat() else 0f
                    meterMaxPeak = 0.0
                    meterMaxGrDb = 0f
                    meterCounter = 0
                }
            }
        }

        out.flip()
    }

    private fun softClipSafety(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.96) return x
        val excess = ax - 0.96
        val capped = 0.96 + 0.04 * (excess / (0.04 + excess))
        return if (x >= 0.0) capped else -capped
    }

    companion object {
        private const val MAX_AUTOEQ_BANDS = 20
        private const val MAX_EQ_BANDS = 20
        private const val LIMITER_CEILING = 0.9772 // -0.2 dBFS

        fun dbToLinear(db: Double): Double = 10.0.pow(db / 20.0)
    }
}
