package com.codetrio.spatialflow.audio.dsp

/**
 * Lock-free live telemetry read by Compose draw-phase visualizers (~20-60 Hz)
 * without triggering StateFlow/recomposition allocation on the real-time audio thread.
 *
 * ponytail: single-process volatile scalar fields; upgrade to ring buffer only if live FFT bars are added.
 */
object EffectsLiveMeters {
    @Volatile var gainReductionDb: Float = 0f
    @Volatile var smartVolumeGainDb: Float = 0f
    @Volatile var outputPeakDb: Float = -60f

    @Volatile var pipelineSampleRateHz: Int = 44100
    @Volatile var pipelineBitDepth: Int = 16
    @Volatile var pipelineEncodingLabel: String = "16-bit PCM"
    @Volatile var pipelineChannels: Int = 2

    @Volatile var detectedReplayGainDb: Float? = null
    @Volatile var detectedReplayPeak: Float? = null
    @Volatile var detectedReplaySource: String = "None"

    fun resetMeters() {
        gainReductionDb = 0f
        smartVolumeGainDb = 0f
        outputPeakDb = -60f
    }

    fun clearTrackReplayGain() {
        detectedReplayGainDb = null
        detectedReplayPeak = null
        detectedReplaySource = "None"
    }
}
