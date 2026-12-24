package com.codetrio.spatialflow.service.dac

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor

/**
 * Audiophile Bit-Perfect AudioProcessorChain for Media3 DefaultAudioSink.
 *
 * In Bit-Perfect mode:
 * - Completely bypasses ALL audio processors (returns empty array), ensuring unmodified PCM
 *   flows directly from decoder to sink output.
 * - Bypasses Sonic speed and pitch alteration (forces PlaybackParameters.DEFAULT).
 * - Bypasses silence skipping.
 *
 * In Standard DSP mode:
 * - Sequentially executes user-configured DSP processors (telemetry, balance, filter, spatial, 8D, reverb).
 * - Followed by silence skipping and SonicAudioProcessor for precise playback speed and pitch manipulation.
 */
@OptIn(UnstableApi::class)
class BitPerfectAudioProcessorChain(
    private val telemetryProcessor: AudioTelemetryProcessor,
    private val balanceProcessor: AudioProcessor,
    private val filterProcessor: AudioProcessor,
    private val masterDspProcessor: AudioProcessor,
    private val spatialAudioProcessor: AudioProcessor,
    private val eightDProcessor: AudioProcessor,
    private val reverbProcessor: AudioProcessor,
    private val isBitPerfectProvider: () -> Boolean
) : DefaultAudioSink.AudioProcessorChain {

    private val silenceSkippingAudioProcessor = SilenceSkippingAudioProcessor()
    private val sonicAudioProcessor = SonicAudioProcessor()

    private val emptyProcessors: Array<AudioProcessor> = emptyArray()
    private val activeProcessors: Array<AudioProcessor> by lazy {
        arrayOf(
            telemetryProcessor,
            balanceProcessor,
            filterProcessor,
            masterDspProcessor,
            spatialAudioProcessor,
            eightDProcessor,
            reverbProcessor,
            silenceSkippingAudioProcessor,
            sonicAudioProcessor
        )
    }

    override fun getAudioProcessors(): Array<AudioProcessor> {
        return if (isBitPerfectProvider()) emptyProcessors else activeProcessors
    }

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        // In Bit-Perfect mode, never apply speed or pitch manipulation to prevent Sonic resampling
        return if (isBitPerfectProvider()) {
            PlaybackParameters.DEFAULT
        } else {
            sonicAudioProcessor.setSpeed(playbackParameters.speed)
            sonicAudioProcessor.setPitch(playbackParameters.pitch)
            playbackParameters
        }
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        // In Bit-Perfect mode, never skip silence to prevent buffer slicing
        return if (isBitPerfectProvider()) {
            false
        } else {
            silenceSkippingAudioProcessor.setEnabled(skipSilenceEnabled)
            skipSilenceEnabled
        }
    }

    override fun getMediaDuration(playoutDuration: Long): Long {
        return if (isBitPerfectProvider()) {
            playoutDuration
        } else {
            sonicAudioProcessor.getMediaDuration(playoutDuration)
        }
    }

    override fun getSkippedOutputFrameCount(): Long {
        return if (isBitPerfectProvider()) {
            0L
        } else {
            silenceSkippingAudioProcessor.skippedFrames
        }
    }
}

