package com.codetrio.spatialflow.service.dac

import android.media.AudioDeviceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import com.codetrio.spatialflow.util.QualityModeSelector
import java.nio.ByteBuffer

/**
 * Audiophile delegating AudioSink for Media3 ExoPlayer.
 *
 * When a USB DAC is connected:
 * - Completely bypasses Java AudioTrack and AudioFlinger.
 * - Routes raw decoded PCM directly into the native C++ Oboe AAudio MMAP stream.
 * - Strict 1:1 matching of native source sample rate and bit depth (no forced upsampling).
 * - Zero effects / Zero sound boosting.
 * - Lazy stream opening: Stream is opened strictly on first buffer arrival.
 * - 30-Second Pause Idle Auto-Suspend: Shuts down hardware DAC stream after 30s paused to preserve battery.
 *
 * When no USB DAC is connected (or fallback needed):
 * - Seamlessly delegates to Media3's DefaultAudioSink.
 */
@OptIn(UnstableApi::class)
class OboeAudioSink(
    private val fallbackSink: AudioSink,
    private val dacFallbackSink: AudioSink = fallbackSink,
    private val isDacConnectedProvider: () -> Boolean = { UsbDacManager.isDacConnected.value },
    private val shouldUseFloatFallbackProvider: () -> Boolean = {
        isDacConnectedProvider() || UsbDacManager.isHighResBluetoothActive()
    }
) : AudioSink {

    companion object {
        private const val TAG = "OboeAudioSink"
        private const val IDLE_SUSPEND_TIMEOUT_MS = 30_000L
        private const val BACKPRESSURE_STALL_WARN_NS = 1_000_000_000L
        private const val BACKPRESSURE_LOG_THROTTLE_NS = 2_000_000_000L
    }

    private var listener: AudioSink.Listener? = null

    @Volatile
    private var isOboeActive = false
    @Volatile
    private var isOboeStarted = false
    @Volatile
    private var isPlaying = false
    @Volatile
    private var handledEndOfStream = false
    @Volatile
    private var oboeAttemptedForCurrentFormat = false
    @Volatile
    private var attemptedDacDeviceId = -1
    @Volatile
    private var lastUseOboe = false
    @Volatile
    private var forceSafePcmFallback = false
    @Volatile
    private var activeFallback: AudioSink = selectFallbackSink()

    private var currentSampleRate = 0
    private var currentBitDepth = 16
    private var currentChannels = 2
    private var currentEncoding = C.ENCODING_PCM_16BIT

    @Volatile
    private var isFirstBufferAfterFlush = true
    @Volatile
    private var startMediaTimeUs: Long = C.TIME_UNSET
    @Volatile
    private var startFramePosition: Long = 0L
    @Volatile
    private var lastRingWriteProgressNs: Long = 0L
    @Volatile
    private var lastBackpressureLogNs: Long = 0L
    @Volatile
    private var preFillBytesWritten: Int = 0
    private var preFillThresholdBytes: Int = 8192

    private var lastFormat: Format? = null
    private var lastSinkConfig: AudioSink.AudioSinkConfig? = null
    private var lastSpecifiedBufferSize: Int = 0
    private var lastOutputChannels: IntArray? = null
    private var lastHasLegacyConfig: Boolean = false

    private val oboeLock = Any()
    private val idleSuspendExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var scratchBytes: ByteArray = ByteArray(0)

    private val idleHandler = Handler(Looper.getMainLooper())
    private val suspendRunnable = Runnable {
        if (!idleSuspendExecutor.isShutdown) {
            idleSuspendExecutor.execute {
                synchronized(oboeLock) {
                    if (!isPlaying && isOboeActive) {
                        Log.i(TAG, "Oboe audio sink idle for 30s while paused: auto-suspending native stream to conserve external DAC power.")
                        NativeOboeEngine.stop()
                        NativeOboeEngine.close()
                        isOboeActive = false
                        isOboeStarted = false
                        UsbDacManager.onOboeStreamInactive()
                    }
                }
            }
        }
    }

    private fun selectFallbackSink(): AudioSink {
        val wantFloatFallback = dacFallbackSink !== fallbackSink && shouldUseFloatFallbackProvider()
        if (!wantFloatFallback) {
            forceSafePcmFallback = false
            return fallbackSink
        }
        return if (forceSafePcmFallback) fallbackSink else dacFallbackSink
    }

    private fun configureFromSavedState(target: AudioSink): Boolean {
        lastSinkConfig?.let {
            target.configure(it)
            if (isPlaying) target.play()
            return true
        }
        val fmt = lastFormat
        if (lastHasLegacyConfig && fmt != null) {
            @Suppress("DEPRECATION")
            target.configure(fmt, lastSpecifiedBufferSize, lastOutputChannels)
            if (isPlaying) target.play()
            return true
        }
        return false
    }

    private fun fallbackToSafePcmOnError(error: Exception): Boolean {
        if (dacFallbackSink === fallbackSink || activeFallback !== dacFallbackSink) {
            return false
        }
        Log.w(TAG, "Float32 fallback sink failed (${error.message}); failing over to 16-bit safe PCM sink", error)
        forceSafePcmFallback = true
        runCatching {
            activeFallback.pause()
            activeFallback.flush()
            activeFallback.reset()
        }
        activeFallback = fallbackSink
        return try {
            configureFromSavedState(fallbackSink)
        } catch (fallbackError: Exception) {
            Log.e(TAG, "Safe 16-bit fallback AudioSink also failed: ${fallbackError.message}", fallbackError)
            false
        }
    }

    private inline fun forEachFallback(action: (AudioSink) -> Unit) {
        action(fallbackSink)
        if (dacFallbackSink !== fallbackSink) {
            action(dacFallbackSink)
        }
    }

    private fun reconfigureActiveFallbackIfNeeded() {
        val desired = selectFallbackSink()
        if (desired === activeFallback) return
        activeFallback.pause()
        activeFallback.flush()
        activeFallback.reset()
        activeFallback = desired
        try {
            configureFromSavedState(desired)
        } catch (e: AudioSink.ConfigurationException) {
            if (fallbackToSafePcmOnError(e)) return
            Log.e(TAG, "Failed to reconfigure switched fallback AudioSink: ${e.message}", e)
            listener?.onAudioSinkError(e)
        }
    }

    private fun handleUnexpectedOboeDisconnectIfNeeded(forceClose: Boolean = false): Boolean {
        val disconnected = synchronized(oboeLock) {
            if (!isOboeActive) return false
            if (!forceClose && !NativeOboeEngine.streamDisconnected && NativeOboeEngine.isStreamOpen) return false
            Log.w(TAG, "Native Oboe stream disconnected; cleanly handing back to AudioSink on playback thread.")
            cancelSuspendTimer()
            NativeOboeEngine.stop()
            NativeOboeEngine.close()
            isOboeActive = false
            isOboeStarted = false
            true
        }
        if (!disconnected) return false
        UsbDacManager.onOboeStreamInactive()
        reconfigureActiveFallbackIfNeeded()
        activeFallback.flush()
        if (isPlaying) {
            activeFallback.play()
        }
        return true
    }

    private fun ensureOboeStartedLocked(): Boolean {
        if (isOboeStarted) return true
        val ok = NativeOboeEngine.start()
        if (ok) {
            isOboeStarted = true
            return true
        }
        return false
    }

    private fun scheduleSuspendTimer() {
        idleHandler.removeCallbacks(suspendRunnable)
        idleHandler.postDelayed(suspendRunnable, IDLE_SUSPEND_TIMEOUT_MS)
    }

    private fun cancelSuspendTimer() {
        idleHandler.removeCallbacks(suspendRunnable)
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
        forEachFallback { it.setListener(listener) }
    }

    override fun setPlayerId(playerId: PlayerId?) {
        forEachFallback { it.setPlayerId(playerId) }
    }

    override fun setClock(clock: Clock) {
        forEachFallback { it.setClock(clock) }
    }

    private fun shouldUseOboeEngine(): Boolean {
        val isDac = isDacConnectedProvider()
        val dacDevice = UsbDacManager.activeDacDevice
        if (!isDac || dacDevice == null || !NativeOboeEngine.isAvailable) return false

        val ctx = UsbDacManager.appContext
        if (ctx != null) {
            val isDirectUsb = QualityModeSelector.isUsbExclusiveModeEnabled(ctx)
            val isBitPerfect = QualityModeSelector.isDacBitPerfectEnabled(ctx)
            val nativeRateEnabled = QualityModeSelector.isNativeSampleRateEnabled(ctx)
            // Oboe opens bit-exact streams without software resampling; if native rate is disabled,
            // route through DefaultAudioSink so AudioFlinger handles sample-rate conversion cleanly.
            if (!isDirectUsb || !isBitPerfect || !nativeRateEnabled) {
                return false
            }
        }
        return true
    }

    private fun openOboeStream(inputFormat: Format): Boolean {
        if (MimeTypes.AUDIO_RAW != inputFormat.sampleMimeType) {
            return false
        }
        val dacDevice = UsbDacManager.activeDacDevice ?: return false
        val requestedRate = if (inputFormat.sampleRate > 0) inputFormat.sampleRate else 48000
        val channels = if (inputFormat.channelCount > 0) inputFormat.channelCount else 2
        val bitDepth = when (inputFormat.pcmEncoding) {
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_32BIT -> 32
            C.ENCODING_PCM_FLOAT -> -32
            else -> 16
        }

        // If an Oboe stream is already running with identical format, retain it for 100% gapless playback!
        if (isOboeActive && !NativeOboeEngine.streamDisconnected && NativeOboeEngine.isStreamOpen &&
            currentSampleRate == requestedRate && currentBitDepth == bitDepth && currentChannels == channels
        ) {
            Log.d(TAG, "Retaining open Oboe stream for gapless playback ($requestedRate Hz, $bitDepth-bit)")
            isFirstBufferAfterFlush = true
            startMediaTimeUs = C.TIME_UNSET
            startFramePosition = 0L
            handledEndOfStream = false
            preFillBytesWritten = 0
            val bytesPerSample = if (bitDepth == 24) 3 else if (bitDepth == 32 || bitDepth == -32) 4 else 2
            // Pre-fill ~40ms of audio before starting AAudio callback to prevent initial underrun crackle
            preFillThresholdBytes = ((requestedRate * channels * bytesPerSample) * 40 / 1000).coerceAtLeast(4096)
            return true
        }

        isOboeStarted = false
        val opened = NativeOboeEngine.openStream(
            deviceId = dacDevice.id,
            sampleRate = requestedRate,
            channels = channels,
            bitDepth = bitDepth
        )

        if (opened) {
            val actualRate = NativeOboeEngine.actualSampleRate.takeIf { it > 0 } ?: requestedRate
            if (actualRate != requestedRate) {
                Log.w(TAG, "Oboe negotiated mismatched rate ($actualRate Hz vs $requestedRate Hz); closing for clean fallback.")
                NativeOboeEngine.stop()
                NativeOboeEngine.close()
                isOboeActive = false
                isOboeStarted = false
                UsbDacManager.onOboeStreamInactive()
                return false
            }

            isOboeActive = true
            currentSampleRate = actualRate
            currentChannels = channels
            currentBitDepth = bitDepth
            currentEncoding = inputFormat.pcmEncoding
            isFirstBufferAfterFlush = true
            startMediaTimeUs = C.TIME_UNSET
            startFramePosition = 0L
            handledEndOfStream = false
            preFillBytesWritten = 0
            val bytesPerSample = if (bitDepth == 24) 3 else if (bitDepth == 32 || bitDepth == -32) 4 else 2
            // Pre-fill ~40ms of audio before starting AAudio callback to prevent initial underrun crackle
            preFillThresholdBytes = ((requestedRate * channels * bytesPerSample) * 40 / 1000).coerceAtLeast(4096)

            val effectiveDepth = NativeOboeEngine.bitDepth.takeIf { it > 0 }
                ?: if (bitDepth == -32) 32 else bitDepth
            UsbDacManager.onOboeStreamActive(actualRate, effectiveDepth, isExclusive = NativeOboeEngine.isExclusive)
            Log.i(TAG, "Oboe Stream established: $actualRate Hz, $effectiveDepth-bit (exclusive=${NativeOboeEngine.isExclusive}) on DAC: ${dacDevice.productName}")
            return true
        } else {
            Log.w(TAG, "Failed to open native Oboe stream on DAC. Falling back to AudioSink.")
            isOboeActive = false
            isOboeStarted = false
            UsbDacManager.onOboeStreamInactive()
            return false
        }
    }

    override fun supportsFormat(format: Format): Boolean {
        if (shouldUseOboeEngine() && MimeTypes.AUDIO_RAW == format.sampleMimeType) {
            return true
        }
        return selectFallbackSink().supportsFormat(format)
    }

    override fun getFormatSupport(format: Format): Int {
        if (shouldUseOboeEngine() && MimeTypes.AUDIO_RAW == format.sampleMimeType) {
            return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }
        return selectFallbackSink().getFormatSupport(format)
    }

    override fun getFormatOffloadSupport(format: Format): androidx.media3.exoplayer.audio.AudioOffloadSupport {
        return selectFallbackSink().getFormatOffloadSupport(format)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (isOboeActive && !NativeOboeEngine.streamDisconnected && NativeOboeEngine.isStreamOpen) {
            if (isFirstBufferAfterFlush || startMediaTimeUs == C.TIME_UNSET) {
                return AudioSink.CURRENT_POSITION_NOT_SET
            }
            val framesPlayed = (NativeOboeEngine.totalFramesRendered - startFramePosition).coerceAtLeast(0L)
            val playedUs = if (currentSampleRate > 0) {
                (framesPlayed * 1_000_000L) / currentSampleRate
            } else 0L
            return startMediaTimeUs + playedUs
        }
        return activeFallback.getCurrentPositionUs(sourceEnded)
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        lastSinkConfig = audioSinkConfig
        lastHasLegacyConfig = false
        configureForFormat(audioSinkConfig.format) { sink ->
            sink.configure(audioSinkConfig)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?
    ) {
        lastSinkConfig = null
        lastSpecifiedBufferSize = specifiedBufferSize
        lastOutputChannels = outputChannels
        lastHasLegacyConfig = true
        configureForFormat(inputFormat) { sink ->
            @Suppress("DEPRECATION")
            sink.configure(inputFormat, specifiedBufferSize, outputChannels)
        }
    }

    private inline fun configureForFormat(
        inputFormat: Format,
        configureFallback: (AudioSink) -> Unit
    ) {
        cancelSuspendTimer()
        this.lastFormat = inputFormat
        handledEndOfStream = false
        oboeAttemptedForCurrentFormat = false
        attemptedDacDeviceId = -1

        val targetFallback = selectFallbackSink()
        if (targetFallback !== activeFallback) {
            activeFallback.reset()
            activeFallback = targetFallback
        }
        // Always configure active fallback sink so it is primed for instant handover
        try {
            configureFallback(activeFallback)
        } catch (e: AudioSink.ConfigurationException) {
            if (!fallbackToSafePcmOnError(e)) throw e
        }

        if (shouldUseOboeEngine() && MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType) {
            val sampleRate = if (inputFormat.sampleRate > 0) inputFormat.sampleRate else 48000
            val channels = if (inputFormat.channelCount > 0) inputFormat.channelCount else 2
            val bitDepth = when (inputFormat.pcmEncoding) {
                C.ENCODING_PCM_24BIT -> 24
                C.ENCODING_PCM_32BIT -> 32
                C.ENCODING_PCM_FLOAT -> -32
                else -> 16
            }

            val closedStale = synchronized(oboeLock) {
                if (isOboeActive && (currentSampleRate != sampleRate || currentBitDepth != bitDepth || currentChannels != channels)) {
                    Log.d(TAG, "Format changed ($currentSampleRate Hz -> $sampleRate Hz), closing existing Oboe stream for lazy re-open on buffer arrival")
                    NativeOboeEngine.stop()
                    NativeOboeEngine.close()
                    isOboeActive = false
                    isOboeStarted = false
                    true
                } else {
                    false
                }
            }
            if (closedStale) {
                UsbDacManager.onOboeStreamInactive()
            }
        } else {
            val closedInactive = synchronized(oboeLock) {
                if (isOboeActive) {
                    NativeOboeEngine.stop()
                    NativeOboeEngine.close()
                    isOboeActive = false
                    isOboeStarted = false
                    true
                } else {
                    false
                }
            }
            if (closedInactive) {
                UsbDacManager.onOboeStreamInactive()
            }
        }
    }

    override fun play() {
        isPlaying = true
        cancelSuspendTimer()
        handleUnexpectedOboeDisconnectIfNeeded()
        val expectsOboeRaw = shouldUseOboeEngine() &&
            (lastFormat == null || MimeTypes.AUDIO_RAW == lastFormat!!.sampleMimeType) &&
            !oboeAttemptedForCurrentFormat
        val startFailed = synchronized(oboeLock) {
            if (isOboeActive && NativeOboeEngine.isStreamOpen && !NativeOboeEngine.streamDisconnected) {
                if (!NativeOboeEngine.hasDrained() && !isOboeStarted) {
                    !ensureOboeStartedLocked()
                } else {
                    false
                }
            } else {
                false
            }
        }
        if (startFailed) {
            handleUnexpectedOboeDisconnectIfNeeded(forceClose = true)
            return
        }
        if (!isOboeActive && !expectsOboeRaw) {
            reconfigureActiveFallbackIfNeeded()
            activeFallback.play()
        }
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val useOboe = shouldUseOboeEngine()
        cancelSuspendTimer()
        if (!lastUseOboe && useOboe) {
            oboeAttemptedForCurrentFormat = false
        }
        lastUseOboe = useOboe

        handleUnexpectedOboeDisconnectIfNeeded()

        // Mid-stream seamless transition without unprompted auto-play or buffer flush
        val closedForFallback = synchronized(oboeLock) {
            if (isOboeActive && !useOboe) {
                Log.i(TAG, "Seamless routing transition: Bit-Perfect/Direct USB disabled -> switching to fallback AudioSink")
                NativeOboeEngine.stop()
                NativeOboeEngine.close()
                isOboeActive = false
                isOboeStarted = false
                preFillBytesWritten = 0
                isFirstBufferAfterFlush = true
                startMediaTimeUs = C.TIME_UNSET
                startFramePosition = 0L
                true
            } else {
                false
            }
        }
        if (closedForFallback) {
            UsbDacManager.onOboeStreamInactive()
            activeFallback.pause()
            activeFallback.flush()
            activeFallback.reset()
            activeFallback = selectFallbackSink()
            runCatching { configureFromSavedState(activeFallback) }
                .onFailure { if (!fallbackToSafePcmOnError(it as? Exception ?: RuntimeException(it))) throw it }
        } else if (useOboe && !isOboeActive && lastFormat != null && MimeTypes.AUDIO_RAW == lastFormat!!.sampleMimeType) {
            val currentDeviceId = UsbDacManager.activeDacDevice?.id ?: -1
            if (!oboeAttemptedForCurrentFormat || attemptedDacDeviceId != currentDeviceId) {
                Log.i(TAG, "Lazy Oboe stream initialization on first buffer arrival")
                oboeAttemptedForCurrentFormat = true
                attemptedDacDeviceId = currentDeviceId
                // Release fallback AudioTrack BEFORE opening AAudio on the same USB DAC to prevent HAL contention
                activeFallback.pause()
                activeFallback.flush()
                activeFallback.reset()
                val opened = synchronized(oboeLock) {
                    openOboeStream(lastFormat!!)
                }
                if (!opened && isPlaying) {
                    activeFallback = selectFallbackSink()
                    runCatching { configureFromSavedState(activeFallback) }
                }
            }
        }

        var oboeStartFailed = false
        val oboeWriteResult: Int = synchronized(oboeLock) {
            if (isOboeActive && NativeOboeEngine.isStreamOpen && !NativeOboeEngine.streamDisconnected) {
                val remaining = buffer.remaining()
                if (remaining == 0) {
                    1
                } else {
                    if (isFirstBufferAfterFlush) {
                        startMediaTimeUs = presentationTimeUs
                        startFramePosition = NativeOboeEngine.totalFramesRendered
                        isFirstBufferAfterFlush = false
                        Log.d(TAG, "Syncing media presentation timebase: startMediaTimeUs=$startMediaTimeUs, startFramePosition=$startFramePosition")
                    }

                    val written = if (buffer.isDirect) {
                        // Zero-copy direct memory write into native lock-free ring buffer
                        NativeOboeEngine.writeDirectBuffer(buffer, buffer.position(), remaining)
                    } else {
                        // Array-backed buffer fallback reusing pre-allocated scratch array
                        if (scratchBytes.size < remaining) {
                            scratchBytes = ByteArray(remaining)
                        }
                        val pos = buffer.position()
                        buffer.get(scratchBytes, 0, remaining)
                        buffer.position(pos)
                        NativeOboeEngine.writeByteArray(scratchBytes, 0, remaining)
                    }

                    val nowNs = System.nanoTime()
                    if (written > 0) {
                        buffer.position(buffer.position() + written)
                        lastRingWriteProgressNs = nowNs
                        if (!isOboeStarted) {
                            preFillBytesWritten += written
                        }
                    }

                    // Pre-fill ring buffer (~40ms) before starting native callback thread to avoid initial underrun distortion
                    if (isPlaying && !isOboeStarted && (preFillBytesWritten >= preFillThresholdBytes || written == 0)) {
                        if (ensureOboeStartedLocked()) {
                            lastRingWriteProgressNs = nowNs
                        } else {
                            oboeStartFailed = true
                        }
                    }

                    // A short write means the ring is full — signal Media3
                    // to hold the remaining buffer and retry, rather than dropping it.
                    if (written < remaining) {
                        if (written == 0 && isPlaying) {
                            if (lastRingWriteProgressNs == 0L) {
                                lastRingWriteProgressNs = nowNs
                            } else if (nowNs - lastRingWriteProgressNs >= BACKPRESSURE_STALL_WARN_NS &&
                                nowNs - lastBackpressureLogNs >= BACKPRESSURE_LOG_THROTTLE_NS
                            ) {
                                lastBackpressureLogNs = nowNs
                                Log.w(TAG, "Ring buffer stalled with zero write progress for >=1s ($remaining bytes pending)")
                            }
                        }
                        0
                    } else {
                        1
                    }
                }
            } else {
                -1
            }
        }
        if (oboeStartFailed) {
            handleUnexpectedOboeDisconnectIfNeeded(forceClose = true)
            return false
        }
        if (oboeWriteResult >= 0) {
            return oboeWriteResult == 1
        }

        reconfigureActiveFallbackIfNeeded()
        return try {
            activeFallback.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        } catch (e: AudioSink.InitializationException) {
            if (fallbackToSafePcmOnError(e)) {
                activeFallback.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            } else {
                throw e
            }
        } catch (e: AudioSink.WriteException) {
            if (fallbackToSafePcmOnError(e)) {
                activeFallback.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            } else {
                throw e
            }
        }
    }

    override fun playToEndOfStream() {
        var eosStartFailed = false
        val handledByOboe = synchronized(oboeLock) {
            if (isOboeActive && !NativeOboeEngine.streamDisconnected && NativeOboeEngine.isStreamOpen) {
                if (isPlaying && !isOboeStarted && preFillBytesWritten > 0) {
                    if (!ensureOboeStartedLocked()) {
                        eosStartFailed = true
                    }
                }
                handledEndOfStream = true
                true
            } else {
                false
            }
        }
        if (eosStartFailed) {
            handleUnexpectedOboeDisconnectIfNeeded(forceClose = true)
            activeFallback.playToEndOfStream()
        } else if (!handledByOboe) {
            activeFallback.playToEndOfStream()
        }
    }

    override fun isEnded(): Boolean {
        if (handleUnexpectedOboeDisconnectIfNeeded()) {
            return activeFallback.isEnded
        }
        if (isOboeActive) {
            return handledEndOfStream && NativeOboeEngine.hasDrained()
        }
        return activeFallback.isEnded
    }

    override fun hasPendingData(): Boolean {
        if (handleUnexpectedOboeDisconnectIfNeeded()) {
            return activeFallback.hasPendingData()
        }
        if (isOboeActive) {
            return !NativeOboeEngine.hasDrained()
        }
        return activeFallback.hasPendingData()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        // In Bit-Perfect Oboe mode, always lock to DEFAULT (1.0f speed & pitch) to prevent resampling
        if (isOboeActive) {
            forEachFallback { it.playbackParameters = PlaybackParameters.DEFAULT }
        } else {
            forEachFallback { it.playbackParameters = playbackParameters }
        }
    }

    override fun getPlaybackParameters(): PlaybackParameters {
        if (isOboeActive) {
            return PlaybackParameters.DEFAULT
        }
        return activeFallback.playbackParameters
    }

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        if (!isOboeActive) {
            forEachFallback { it.setSkipSilenceEnabled(skipSilenceEnabled) }
        }
    }

    override fun getSkipSilenceEnabled(): Boolean {
        return if (isOboeActive) false else activeFallback.skipSilenceEnabled
    }

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        forEachFallback { it.setAudioAttributes(audioAttributes) }
    }

    override fun getAudioAttributes(): AudioAttributes? {
        return activeFallback.audioAttributes
    }

    override fun getAudioCapabilities(): AudioCapabilities? {
        return selectFallbackSink().audioCapabilities
    }

    override fun getAudioTrackBufferSizeUs(): Long {
        return activeFallback.audioTrackBufferSizeUs
    }

    override fun setAudioSessionId(audioSessionId: Int) {
        forEachFallback { it.setAudioSessionId(audioSessionId) }
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
        if (!isOboeActive) {
            forEachFallback { it.setAuxEffectInfo(auxEffectInfo) }
        }
    }

    override fun enableTunnelingV21() {
        forEachFallback { it.enableTunnelingV21() }
    }

    override fun disableTunneling() {
        forEachFallback { it.disableTunneling() }
    }

    override fun setVirtualDeviceId(virtualDeviceId: Int) {
        forEachFallback { it.setVirtualDeviceId(virtualDeviceId) }
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        forEachFallback { it.setOutputStreamOffsetUs(outputStreamOffsetUs) }
    }

    @RequiresApi(29)
    override fun setOffloadMode(offloadMode: Int) {
        forEachFallback { it.setOffloadMode(offloadMode) }
    }

    @RequiresApi(29)
    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) {
        forEachFallback { it.setOffloadDelayPadding(delayInFrames, paddingInFrames) }
    }

    override fun setAudioOutputProvider(audioOutputProvider: AudioOutputProvider) {
        forEachFallback { it.setAudioOutputProvider(audioOutputProvider) }
    }

    override fun setVolume(volume: Float) {
        // When Oboe is active, volume is locked to 1.0f unity gain for bit-perfection
        if (isOboeActive) {
            forEachFallback { it.setVolume(1.0f) }
        } else {
            forEachFallback { it.setVolume(volume) }
        }
    }

    override fun pause() {
        isPlaying = false
        lastRingWriteProgressNs = 0L
        val pausedOboe = synchronized(oboeLock) {
            if (isOboeActive) {
                NativeOboeEngine.pause()
                isOboeStarted = false
                true
            } else {
                false
            }
        }
        if (pausedOboe) {
            scheduleSuspendTimer()
        } else {
            activeFallback.pause()
        }
    }

    override fun flush() {
        cancelSuspendTimer()
        lastRingWriteProgressNs = 0L
        preFillBytesWritten = 0
        synchronized(oboeLock) {
            if (isOboeActive) {
                NativeOboeEngine.flush()
                isOboeStarted = false
            }
        }
        isFirstBufferAfterFlush = true
        startMediaTimeUs = C.TIME_UNSET
        startFramePosition = 0L
        handledEndOfStream = false
        activeFallback.flush()
    }

    override fun reset() {
        cancelSuspendTimer()
        isPlaying = false
        forceSafePcmFallback = false
        lastRingWriteProgressNs = 0L
        lastBackpressureLogNs = 0L
        preFillBytesWritten = 0
        oboeAttemptedForCurrentFormat = false
        attemptedDacDeviceId = -1
        val closedOboe = synchronized(oboeLock) {
            if (isOboeActive) {
                NativeOboeEngine.stop()
                NativeOboeEngine.close()
                isOboeActive = false
                isOboeStarted = false
                true
            } else {
                false
            }
        }
        if (closedOboe) {
            UsbDacManager.onOboeStreamInactive()
        }
        isFirstBufferAfterFlush = true
        startMediaTimeUs = C.TIME_UNSET
        startFramePosition = 0L
        handledEndOfStream = false
        forEachFallback { it.reset() }
    }

    override fun release() {
        cancelSuspendTimer()
        idleSuspendExecutor.shutdown()
        isPlaying = false
        lastRingWriteProgressNs = 0L
        lastBackpressureLogNs = 0L
        oboeAttemptedForCurrentFormat = false
        attemptedDacDeviceId = -1
        val closedOboe = synchronized(oboeLock) {
            if (isOboeActive) {
                NativeOboeEngine.stop()
                NativeOboeEngine.close()
                isOboeActive = false
                isOboeStarted = false
                true
            } else {
                false
            }
        }
        if (closedOboe) {
            UsbDacManager.onOboeStreamInactive()
        }
        isFirstBufferAfterFlush = true
        startMediaTimeUs = C.TIME_UNSET
        startFramePosition = 0L
        handledEndOfStream = false
        forEachFallback { it.release() }
    }

    override fun handleDiscontinuity() {
        activeFallback.handleDiscontinuity()
    }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        forEachFallback { it.setPreferredDevice(audioDeviceInfo) }
    }
}
