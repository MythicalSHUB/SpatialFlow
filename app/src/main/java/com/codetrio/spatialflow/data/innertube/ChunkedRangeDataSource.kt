package com.codetrio.spatialflow.data.innertube

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.InterruptedIOException
import kotlin.math.min

/**
 * High-performance DataSource that splits continuous media streams into bounded HTTP Range requests.
 *
 * Background:
 * Google Video (googlevideo.com) and various CDNs aggressively throttle unbounded GET streams down
 * to playback consumption speed (~15 kB/s). By requesting bounded range segments (e.g. 2MB chunks),
 * CDN throttling is bypassed, allowing each chunk to stream at line rate (5-20 MB/s).
 *
 * This allows SpatialFlow to build a resilient playback cushion in seconds, preventing playback
 * stalling and dropouts during transient network dips.
 */
@OptIn(UnstableApi::class)
class ChunkedRangeDataSource(
    private val upstream: DataSource,
    private val defaultChunkBytes: Long = DEFAULT_CHUNK_SIZE
) : DataSource {

    companion object {
        private const val TAG = "ChunkedRangeDataSource"
        const val DEFAULT_CHUNK_SIZE: Long = 2 * 1024 * 1024L // 2 MB chunks for throttled GoogleVideo
        const val LARGE_CDN_CHUNK_SIZE: Long = 8 * 1024 * 1024L // 8 MB chunks for Lossless/FLAC CDNs
    }

    private var baseSpec: DataSpec? = null
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var chunkRemaining: Long = 0L
    private var activeChunkBytes: Long = defaultChunkBytes
    private var passthrough: Boolean = false
    private var isChunkOpen: Boolean = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        this.baseSpec = dataSpec
        this.currentPosition = dataSpec.position
        this.isChunkOpen = false

        val uriStr = dataSpec.uri.toString()
        val isGoogleVideo = uriStr.contains("googlevideo.com", ignoreCase = true)
        activeChunkBytes = if (isGoogleVideo) defaultChunkBytes else maxOf(defaultChunkBytes, LARGE_CDN_CHUNK_SIZE)
        val clenFromStr = if (uriStr.contains("clen=")) {
            uriStr.substringAfter("clen=").substringBefore("&").toLongOrNull()
        } else null
        val clen = clenFromStr ?: runCatching { dataSpec.uri.getQueryParameter("clen")?.toLongOrNull() }.getOrNull()

        val totalLength = clen ?: if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.position + dataSpec.length
        } else null

        if (totalLength == null || totalLength <= dataSpec.position) {
            // Cannot reliably chunk without known content length; fallback to direct passthrough
            passthrough = true
            isChunkOpen = true
            return try {
                upstream.open(dataSpec)
            } catch (e: Exception) {
                if (e !is InterruptedIOException) {
                    Log.w(TAG, "Upstream stream failed for ${dataSpec.uri.host ?: "unknown"}: ${e.message}")
                }
                throw e
            }
        }

        passthrough = false
        val fullContentEnd = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.position + dataSpec.length
        } else {
            totalLength
        }

        if (fullContentEnd == C.LENGTH_UNSET.toLong() || fullContentEnd <= dataSpec.position) {
            passthrough = true
            isChunkOpen = true
            return upstream.open(dataSpec)
        }

        bytesRemaining = fullContentEnd - dataSpec.position
        openNextChunk()
        return bytesRemaining
    }

    private fun openNextChunk() {
        val base = baseSpec ?: return
        if (isChunkOpen) {
            try {
                upstream.close()
            } catch (_: Exception) {}
            isChunkOpen = false
        }

        val chunkSize = min(activeChunkBytes, bytesRemaining)
        if (chunkSize <= 0) return

        val chunkSpec = base.buildUpon()
            .setPosition(currentPosition)
            .setLength(chunkSize)
            .build()

        try {
            upstream.open(chunkSpec)
            chunkRemaining = chunkSize
            isChunkOpen = true
        } catch (e: Exception) {
            if (e !is InterruptedIOException) {
                Log.w(TAG, "Failed opening chunk at $currentPosition (size $chunkSize): ${e.message}")
            }
            throw e
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) {
            return upstream.read(buffer, offset, length)
        }

        if (bytesRemaining <= 0L) {
            return C.RESULT_END_OF_INPUT
        }

        if (chunkRemaining <= 0L) {
            openNextChunk()
        }

        val bytesToRead = min(length.toLong(), chunkRemaining).toInt()
        val bytesRead = upstream.read(buffer, offset, bytesToRead)
        if (bytesRead == C.RESULT_END_OF_INPUT) {
            return if (bytesRemaining <= 0L) C.RESULT_END_OF_INPUT else {
                // If chunk ended prematurely, try opening next chunk once
                openNextChunk()
                val retryRead = upstream.read(buffer, offset, min(length.toLong(), chunkRemaining).toInt())
                if (retryRead > 0) {
                    currentPosition += retryRead
                    bytesRemaining -= retryRead
                    chunkRemaining -= retryRead
                }
                retryRead
            }
        }

        if (bytesRead > 0) {
            currentPosition += bytesRead
            bytesRemaining -= bytesRead
            chunkRemaining -= bytesRead
        }
        return bytesRead
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (isChunkOpen) {
            try {
                upstream.close()
            } catch (_: Exception) {}
            isChunkOpen = false
        }
        baseSpec = null
        currentPosition = 0L
        bytesRemaining = 0L
        chunkRemaining = 0L
        passthrough = false
    }

    /**
     * Factory providing [ChunkedRangeDataSource] instances.
     */
    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkBytes: Long = DEFAULT_CHUNK_SIZE
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return ChunkedRangeDataSource(upstreamFactory.createDataSource(), chunkBytes)
        }
    }
}

