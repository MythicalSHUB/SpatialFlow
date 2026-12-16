package com.codetrio.spatialflow.service.dac

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.codetrio.spatialflow.util.PlayerHapticManager
import kotlin.math.abs

/**
 * Post-effects audio session tap using [Visualizer] (`RECORD_AUDIO`) so EQ, BassBoost,
 * and LoudnessEnhancer adjustments flow directly into [PlayerHapticManager]'s MIR DSP pipeline.
 * Falls back transparently to [AudioTelemetryProcessor] whenever `RECORD_AUDIO` is not granted
 * or the active output session rejects Visualizer capture.
 */
class PlaybackVisualizerTap(
    private val context: Context,
    private val hapticManager: PlayerHapticManager,
) {
    private var visualizer: Visualizer? = null
    private var attachedSessionId: Int = -1
    private var pcmScratch = FloatArray(1024)

    @Synchronized
    fun sync(audioSessionId: Int, shouldCapture: Boolean) {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        if (!shouldCapture || !hasPermission || audioSessionId <= 0) {
            release()
            return
        }

        if (visualizer != null && attachedSessionId == audioSessionId) {
            runCatching { visualizer?.enabled = true }
            hapticManager.isVisualizerTapActive = true
            return
        }

        release()

        try {
            val v = Visualizer(audioSessionId)
            val range = Visualizer.getCaptureSizeRange()
            val maxSize = range.getOrElse(1) { 1024 }.coerceIn(256, 1024)
            if (pcmScratch.size < maxSize) {
                pcmScratch = FloatArray(maxSize)
            }
            v.captureSize = maxSize
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (waveform == null || waveform.isEmpty()) return
                        val count = minOf(waveform.size, pcmScratch.size)
                        var maxAbs = 0f
                        var sumSq = 0.0
                        val scale = 1.0f / 128.0f
                        for (i in 0 until count) {
                            val centered = ((waveform[i].toInt() and 0xFF) - 128) * scale
                            pcmScratch[i] = centered
                            val mag = abs(centered)
                            if (mag > maxAbs) maxAbs = mag
                            sumSq += (centered * centered).toDouble()
                        }
                        val rms = if (count > 0) kotlin.math.sqrt(sumSq / count).toFloat() else 0f
                        val srHz = (samplingRate / 1000).coerceIn(8000, 48000)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            hapticManager.ingestVisualizerPcm(
                                samples = pcmScratch,
                                count = count,
                                sampleRate = srHz,
                                hasSignal = maxAbs > 0.004f,
                                rms = rms,
                            )
                        }
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        // Waveform mode already supplies high-resolution time-domain PCM to HapticDspPipeline.
                    }
                },
                Visualizer.getMaxCaptureRate(),
                true,
                false,
            )
            v.enabled = true
            visualizer = v
            attachedSessionId = audioSessionId
            hapticManager.isVisualizerTapActive = true
            Log.d(TAG, "Visualizer active on session=$audioSessionId, size=$maxSize")
        } catch (e: SecurityException) {
            Log.w(TAG, "RECORD_AUDIO denied for Visualizer; using ExoPlayer PCM: ${e.message}")
            release()
        } catch (e: Exception) {
            Log.w(TAG, "Visualizer init unavailable on session=$audioSessionId; using ExoPlayer PCM: ${e.message}")
            release()
        }
    }

    @Synchronized
    fun release() {
        val current = visualizer
        visualizer = null
        attachedSessionId = -1
        hapticManager.isVisualizerTapActive = false
        if (current != null) {
            try {
                current.enabled = false
            } catch (_: Exception) {}
            try {
                current.release()
            } catch (_: Exception) {}
        }
    }

    private companion object {
        const val TAG = "PlaybackVisualizerTap"
    }
}
