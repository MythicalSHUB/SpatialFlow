package com.codetrio.spatialflow.service

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight `[STREAM_DIAG]` runtime telemetry for diagnosing online streaming stalls
 * without touching audio DSP, OboeAudioSink, or bit-perfect paths.
 */
@OptIn(UnstableApi::class)
object StreamingDiagnostics {

    private const val TAG = "STREAM_DIAG"

    @Volatile
    var enabled: Boolean = true

    @Volatile
    var onUnderrunListener: ((elapsedSinceLastFeedMs: Long) -> Unit)? = null

    private val totalBytesRead = AtomicLong(0L)
    private val windowBytes = AtomicLong(0L)
    private val windowStartMs = AtomicLong(SystemClock.elapsedRealtime())
    private val readCount = AtomicLong(0L)
    private val readLatencySumNs = AtomicLong(0L)
    private val readLatencyMaxMs = AtomicLong(0L)
    private val isActiveOnline = AtomicBoolean(false)

    @Volatile private var activeAudioBitrateBps: Int = 0
    @Volatile private var lastMeasuredKbpsDown: Long = -1L
    @Volatile private var lastDecoderCounters: DecoderCounters? = null
    @Volatile private var lastInputQueued: Int = 0
    @Volatile private var lastOutputRendered: Int = 0
    @Volatile private var lastDropped: Int = 0
    @Volatile private var lastSummaryLogMs: Long = 0L

    fun onTrackStarted(isOnline: Boolean, label: String) {
        isActiveOnline.set(isOnline)
        totalBytesRead.set(0L)
        windowBytes.set(0L)
        windowStartMs.set(SystemClock.elapsedRealtime())
        readCount.set(0L)
        readLatencySumNs.set(0L)
        readLatencyMaxMs.set(0L)
        activeAudioBitrateBps = 0
        lastMeasuredKbpsDown = -1L
        lastInputQueued = 0
        lastOutputRendered = 0
        lastDropped = 0
        lastSummaryLogMs = 0L
        if (enabled && isOnline) {
            Log.i(TAG, "TRACK_START online=true target=$label")
        }
    }

    fun setEstimatedStreamBitrateBps(bps: Int) {
        if (bps > 0) {
            activeAudioBitrateBps = bps
        }
    }

    fun getActiveStreamBitrateBps(): Int = activeAudioBitrateBps

    /**
     * Checks whether current observed download throughput is below [minRatio] of the active
     * stream bitrate (e.g. FLAC where Format.bitrate is -1 and estimated bitrate is set externally).
     */
    fun isBelowEstimatedBitrate(minRatio: Double = 0.75): Boolean {
        val targetBps = activeAudioBitrateBps
        if (targetBps <= 0) return false
        val targetKbps = targetBps / 1000.0
        val now = SystemClock.elapsedRealtime()
        val dtMs = now - windowStartMs.get()
        val observedKbps = if (dtMs >= 1000L) {
            ((windowBytes.get() * 1000L) / dtMs * 8L) / 1000L
        } else {
            lastMeasuredKbpsDown
        }
        return observedKbps >= 0L && observedKbps < (targetKbps * minRatio)
    }

    fun onHttpResponse(
        host: String,
        code: Int,
        protocol: String,
        rangeHeader: String?,
        contentRange: String?,
        contentLength: String?,
        ttfbMs: Long
    ) {
        if (!enabled || !isActiveOnline.get()) return
        Log.i(
            TAG,
            "HTTP_RESP host=$host status=$code proto=$protocol ttfbMs=$ttfbMs reqRange=${rangeHeader ?: "-"} respRange=${contentRange ?: "-"} len=${contentLength ?: "-"}"
        )
    }

    fun onChunkEvent(event: String, host: String, position: Long, length: Long, elapsedMs: Long, detail: String = "") {
        if (!enabled || !isActiveOnline.get()) return
        Log.d(TAG, "CHUNK $event host=$host pos=$position len=$length ms=$elapsedMs $detail".trim())
    }

    fun onReadSample(bytes: Int, latencyNs: Long) {
        if (!enabled || !isActiveOnline.get()) return
        if (bytes > 0) {
            totalBytesRead.addAndGet(bytes.toLong())
            windowBytes.addAndGet(bytes.toLong())
        }
        readCount.incrementAndGet()
        readLatencySumNs.addAndGet(latencyNs)
        val ms = latencyNs / 1_000_000L
        var prev = readLatencyMaxMs.get()
        while (ms > prev && !readLatencyMaxMs.compareAndSet(prev, ms)) {
            prev = readLatencyMaxMs.get()
        }
    }

    val transferListener: TransferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            if (!enabled || !isNetwork || !isActiveOnline.get()) return
            Log.d(TAG, "XFER_START host=${dataSpec.uri.host} pos=${dataSpec.position} len=${dataSpec.length}")
        }
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {}
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            if (!enabled || !isNetwork || !isActiveOnline.get()) return
            Log.d(TAG, "XFER_END host=${dataSpec.uri.host} pos=${dataSpec.position}")
        }
    }

    fun samplePeriodic(player: ExoPlayer) {
        if (!enabled || !isActiveOnline.get()) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSummaryLogMs < 1000L) return
        lastSummaryLogMs = now

        val dtMs = (now - windowStartMs.getAndSet(now)).coerceAtLeast(1L)
        val bytesInWin = windowBytes.getAndSet(0L)
        val bps = (bytesInWin * 1000L) / dtMs
        val kbpsDown = (bps * 8L) / 1000L
        lastMeasuredKbpsDown = kbpsDown
        val bufferedDurMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)

        val reads = readCount.getAndSet(0L)
        val avgLatMs = if (reads > 0) (readLatencySumNs.getAndSet(0L) / reads) / 1_000_000L else { readLatencySumNs.set(0L); 0L }
        val maxLatMs = readLatencyMaxMs.getAndSet(0L)

        val counters = lastDecoderCounters?.also { it.ensureUpdated() }
        val inDelta = if (counters != null) counters.queuedInputBufferCount - lastInputQueued.also { lastInputQueued = counters.queuedInputBufferCount } else 0
        val outDelta = if (counters != null) counters.renderedOutputBufferCount - lastOutputRendered.also { lastOutputRendered = counters.renderedOutputBufferCount } else 0
        val dropDelta = if (counters != null) counters.droppedBufferCount - lastDropped.also { lastDropped = counters.droppedBufferCount } else 0

        val streamKbps = activeAudioBitrateBps / 1000
        val stateStr = when (player.playbackState) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "?"
        }
        val bottleneck = when {
            player.playbackState == Player.STATE_BUFFERING && bps == 0L && maxLatMs >= 500L -> "UPSTREAM_STALL"
            player.playbackState == Player.STATE_BUFFERING && streamKbps > 0 && kbpsDown < streamKbps -> "UPSTREAM_THROTTLED"
            player.playbackState == Player.STATE_BUFFERING && bufferedDurMs > 3000L -> "MEDIA3_OR_DECODER_HOLD"
            inDelta == 0 && outDelta == 0 && player.isPlaying -> "DECODER_IDLE"
            else -> "OK"
        }

        Log.i(
            TAG,
            "TICK state=$stateStr playing=${player.isPlaying} pos=${player.currentPosition}ms bufDur=${bufferedDurMs}ms " +
                "down=${bytesInWin / 1024}KB/s(${kbpsDown}kbps) stream=${streamKbps}kbps totalRead=${totalBytesRead.get() / 1024}KB " +
                "readLatAvg=${avgLatMs}ms readLatMax=${maxLatMs}ms decIn=+$inDelta decOut=+$outDelta drop=+$dropDelta hint=$bottleneck"
        )
    }

    fun attachToPlayer(player: ExoPlayer, isActiveProvider: () -> Boolean) {
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                val bufDur = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
                val volStr = String.format(java.util.Locale.US, "%.2f", player.volume)
                Log.i(TAG, "PLAYBACK_STATE state=$state pos=${player.currentPosition}ms bufDur=${bufDur}ms totalBuf=${player.totalBufferedDuration}ms vol=$volStr")
            }

            override fun onIsLoadingChanged(eventTime: AnalyticsListener.EventTime, isLoading: Boolean) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                val bufDur = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
                Log.d(TAG, "LOADING_STATE isLoading=$isLoading pos=${player.currentPosition}ms bufDur=${bufDur}ms")
            }

            override fun onLoadStarted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    Log.d(TAG, "LOAD_START host=${loadEventInfo.uri.host} pos=${loadEventInfo.dataSpec.position} len=${loadEventInfo.dataSpec.length}")
                }
            }

            override fun onLoadCompleted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) {
                    Log.d(TAG, "LOAD_DONE bytes=${loadEventInfo.bytesLoaded} durMs=${loadEventInfo.loadDurationMs}")
                }
            }

            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean
            ) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                Log.w(TAG, "LOAD_ERROR canceled=$wasCanceled bytes=${loadEventInfo.bytesLoaded} durMs=${loadEventInfo.loadDurationMs} err=${error.message}")
            }

            override fun onAudioEnabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
                if (!isActiveProvider()) return
                lastDecoderCounters = decoderCounters
                lastInputQueued = decoderCounters.queuedInputBufferCount
                lastOutputRendered = decoderCounters.renderedOutputBufferCount
                lastDropped = decoderCounters.droppedBufferCount
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                Log.i(TAG, "DECODER_INIT name=$decoderName initMs=$initializationDurationMs")
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                if (!isActiveProvider()) return
                if (format.bitrate > 0) activeAudioBitrateBps = format.bitrate
                if (enabled && isActiveOnline.get()) {
                    Log.i(TAG, "AUDIO_FMT mime=${format.sampleMimeType} sr=${format.sampleRate} ch=${format.channelCount} bitrate=${format.bitrate}")
                }
            }

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                if (!isActiveProvider() || !isActiveOnline.get()) return
                if (enabled) {
                    Log.w(TAG, "AUDIO_UNDERRUN bufBytes=$bufferSize bufMs=$bufferSizeMs elapsedNoFeedMs=$elapsedSinceLastFeedMs")
                }
                onUnderrunListener?.invoke(elapsedSinceLastFeedMs)
            }

            override fun onAudioDisabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
                if (!isActiveProvider()) return
                if (lastDecoderCounters === decoderCounters) lastDecoderCounters = null
            }

            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
                if (!enabled || !isActiveProvider() || !isActiveOnline.get()) return
                Log.e(TAG, "PLAYER_ERROR code=${error.errorCodeName} msg=${error.message}")
            }
        })
    }
}

/**
 * Detects chronic streaming starvation across brief STATE_READY bounces (e.g. 1.5s–5s bursts
 * between AUDIO_UNDERRUN stalls) and guarantees at most one automatic failover per track.
 */
internal class RollingRebufferDetector(
    private val windowMs: Long = 25_000L,
    private val threshold: Int = 2,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime
) {
    private val underrunTimes = ArrayDeque<Long>()
    private val bufferingTimes = ArrayDeque<Long>()
    private var failoverFiredForTrack = false
    private var activeTrackKey: String = ""

    fun onTrackChanged(trackKey: String) {
        if (trackKey != activeTrackKey) {
            activeTrackKey = trackKey
            underrunTimes.clear()
            bufferingTimes.clear()
            failoverFiredForTrack = false
        }
    }

    fun reset() {
        underrunTimes.clear()
        bufferingTimes.clear()
        failoverFiredForTrack = false
    }

    fun recordUnderrun(): Boolean = recordEvent(underrunTimes)

    fun recordBufferingStall(): Boolean = recordEvent(bufferingTimes)

    fun markFailoverTriggered(): Boolean {
        if (failoverFiredForTrack) return false
        failoverFiredForTrack = true
        return true
    }

    fun hasFailoverFired(): Boolean = failoverFiredForTrack

    private fun recordEvent(queue: ArrayDeque<Long>): Boolean {
        if (failoverFiredForTrack) return false
        val now = clockMs()
        val cutoff = now - windowMs
        while (queue.isNotEmpty() && queue.first() < cutoff) {
            queue.removeFirst()
        }
        queue.addLast(now)
        if (queue.size >= threshold) {
            failoverFiredForTrack = true
            return true
        }
        return false
    }
}
