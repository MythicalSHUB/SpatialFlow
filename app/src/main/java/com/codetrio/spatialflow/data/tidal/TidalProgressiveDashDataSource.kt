package com.codetrio.spatialflow.data.tidal

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Custom ExoPlayer DataSource that intercepts `tidal-dash://stream?manifest=<path>`.
 * Sequentially loads Tidal DASH segments, extracts raw FLAC metadata and mdat payloads,
 * and streams pure, container-less FLAC audio directly into ExoPlayer.
 */
@OptIn(UnstableApi::class)
class TidalProgressiveDashDataSource(
    private val httpClient: OkHttpClient
) : BaseDataSource(true) {

    private var currentUri: Uri? = null
    private var segmentUrls: List<String> = emptyList()
    private var nextSegmentIndex = 0
    private var pendingBytes = ByteArray(0)
    private var pendingOffset = 0
    private var bytesRemaining = C.LENGTH_UNSET.toLong()
    private var opened = false
    private var prefetchExecutor: ExecutorService? = null
    private val prefetchFutures = ConcurrentHashMap<Int, Future<ByteArray>>()

    companion object {
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36"
        private const val MP4_BOX_HEADER_SIZE = 8
        private const val MP4_EXTENDED_BOX_HEADER_SIZE = 16
        private const val PREFETCH_AHEAD = 3
    }

    override fun open(dataSpec: DataSpec): Long {
        val manifestPath = dataSpec.uri.getQueryParameter("manifest")
            ?.takeIf(String::isNotBlank)
            ?: throw IOException("TIDAL progressive stream did not include a manifest")
        val manifestFile = File(manifestPath)
        if (!manifestFile.isFile) throw IOException("TIDAL progressive manifest is unavailable")

        val urls = runCatching {
            manifestFile.readLines().filter { it.isNotBlank() && (it.startsWith("http://") || it.startsWith("https://")) }
        }.getOrElse { error ->
            throw IOException("TIDAL progressive manifest could not be parsed", error)
        }

        if (urls.isEmpty()) {
            throw IOException("TIDAL progressive manifest did not contain absolute segments")
        }

        currentUri = dataSpec.uri
        segmentUrls = urls
        nextSegmentIndex = 1
        pendingBytes = fetchSegmentWithRetry(urls.first(), 0)
        pendingOffset = 0
        bytesRemaining = C.LENGTH_UNSET.toLong()
        opened = true
        prefetchExecutor = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "TidalDashPrefetch").apply { isDaemon = true }
        }
        schedulePrefetchWindow(fromIndex = 1)
        transferStarted(dataSpec)

        try {
            if (dataSpec.position > 0L) skipFully(dataSpec.position)
            bytesRemaining = dataSpec.length
            return bytesRemaining
        } catch (error: CancellationException) {
            close()
            throw error
        } catch (error: Throwable) {
            close()
            if (error is IOException) throw error
            throw IOException("TIDAL progressive stream seek failed", error)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!opened) throw IOException("TIDAL progressive stream is not open")
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        if (pendingOffset >= pendingBytes.size && !loadNextSegment()) {
            return C.RESULT_END_OF_INPUT
        }

        var available = pendingBytes.size - pendingOffset
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            available = minOf(available.toLong(), bytesRemaining).toInt()
        }
        if (available <= 0) return C.RESULT_END_OF_INPUT

        val count = minOf(length, available)
        pendingBytes.copyInto(buffer, offset, pendingOffset, pendingOffset + count)
        pendingOffset += count
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= count
        bytesTransferred(count)
        return count
    }

    private fun schedulePrefetchWindow(fromIndex: Int) {
        val executor = prefetchExecutor ?: return
        if (executor.isShutdown) return
        val endIndex = minOf(fromIndex + PREFETCH_AHEAD - 1, segmentUrls.lastIndex)
        for (idx in fromIndex..endIndex) {
            if (!prefetchFutures.containsKey(idx)) {
                val url = segmentUrls[idx]
                runCatching {
                    val future = executor.submit<ByteArray> { fetchSegmentWithRetry(url, idx) }
                    prefetchFutures[idx] = future
                }
            }
        }
    }

    private fun loadNextSegment(): Boolean {
        if (nextSegmentIndex >= segmentUrls.size) return false
        val segmentIndex = nextSegmentIndex
        val prefetched = prefetchFutures.remove(segmentIndex)
        val payload = if (prefetched != null) {
            try {
                prefetched.get()
            } catch (e: ExecutionException) {
                val cause = e.cause
                if (cause is IOException) throw cause
                throw IOException("TIDAL FLAC segment ${segmentIndex + 1} failed", cause)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("TIDAL FLAC segment ${segmentIndex + 1} interrupted", e)
            }
        } else {
            fetchSegmentWithRetry(segmentUrls[segmentIndex], segmentIndex)
        }
        nextSegmentIndex++
        schedulePrefetchWindow(fromIndex = nextSegmentIndex)
        pendingBytes = payload
        pendingOffset = 0
        return pendingBytes.isNotEmpty()
    }

    private fun fetchSegmentWithRetry(url: String, segmentIndex: Int): ByteArray {
        return try {
            fetchSegment(url, segmentIndex)
        } catch (firstError: IOException) {
            try {
                Thread.sleep(150L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw firstError
            }
            fetchSegment(url, segmentIndex)
        }
    }

    private fun fetchSegment(url: String, segmentIndex: Int): ByteArray {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "audio/flac,audio/*,*/*;q=0.8")
            .header("Accept-Encoding", "identity")
            .header("User-Agent", BROWSER_USER_AGENT)
            .get()
            .build()

        val rawBytes = try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("TIDAL FLAC segment ${segmentIndex + 1} HTTP ${response.code}")
                }
                response.body.bytes()
            }
        } catch (error: IOException) {
            throw error
        } catch (error: Throwable) {
            throw IOException("TIDAL FLAC segment ${segmentIndex + 1} failed", error)
        }

        // Remux fMP4 container to pure FLAC audio bytes
        return try {
            if (segmentIndex == 0) {
                // Init segment: extract FLAC metadata header block if fMP4 wrapped
                if (rawBytes.indexOfAscii("dfLa") >= 4) {
                    extractFlacMetadataBlocks(rawBytes)
                } else {
                    rawBytes
                }
            } else {
                // Media segment: extract mdat audio payload
                if (rawBytes.indexOfAscii("mdat") >= 0) {
                    extractMdatPayloads(rawBytes)
                } else {
                    rawBytes
                }
            }
        } catch (e: Exception) {
            rawBytes
        }
    }

    private fun extractFlacMetadataBlocks(initBytes: ByteArray): ByteArray {
        val typeOffset = initBytes.indexOfAscii("dfLa")
        if (typeOffset < 4) return initBytes
        val boxStart = typeOffset - 4
        val boxSize = initBytes.readMp4BoxSize(boxStart)
        val boxEnd = boxStart + boxSize
        val payloadStart = typeOffset + 8
        if (boxSize < 16 || payloadStart + 4 > boxEnd || boxEnd > initBytes.size) {
            return initBytes
        }
        val metadataBlocks = initBytes.copyOfRange(payloadStart, boxEnd)
        val firstBlockType = metadataBlocks[0].toInt() and 0x7f
        val firstBlockLength =
            ((metadataBlocks[1].toInt() and 0xff) shl 16) or
                ((metadataBlocks[2].toInt() and 0xff) shl 8) or
                (metadataBlocks[3].toInt() and 0xff)
        if (firstBlockType != 0 || firstBlockLength != 34 || metadataBlocks.size < 4 + firstBlockLength) {
            return initBytes
        }
        return metadataBlocks
    }

    private fun extractMdatPayloads(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(bytes.size)
        writeMdatPayloads(bytes, output)
        val result = output.toByteArray()
        return if (result.isNotEmpty()) result else bytes
    }

    private fun writeMdatPayloads(bytes: ByteArray, out: OutputStream) {
        var offset = 0
        while (offset + MP4_BOX_HEADER_SIZE <= bytes.size) {
            val size = bytes.readMp4BoxSize(offset)
            val type = bytes.readMp4BoxType(offset + 4)
            val headerSize = if (bytes.readUInt32(offset) == 1L) MP4_EXTENDED_BOX_HEADER_SIZE else MP4_BOX_HEADER_SIZE
            val boxEnd = offset + size
            if (size < headerSize || boxEnd > bytes.size) break
            if (type == "mdat") {
                out.write(bytes, offset + headerSize, size - headerSize)
            }
            offset = boxEnd
        }
    }

    private fun ByteArray.indexOfAscii(value: String): Int {
        val needle = value.toByteArray(Charsets.US_ASCII)
        if (needle.isEmpty() || size < needle.size) return -1
        for (index in 0..size - needle.size) {
            var matches = true
            for (needleIndex in needle.indices) {
                if (this[index + needleIndex] != needle[needleIndex]) {
                    matches = false
                    break
                }
            }
            if (matches) return index
        }
        return -1
    }

    private fun ByteArray.readMp4BoxSize(offset: Int): Int {
        val size32 = readUInt32(offset)
        val size = when (size32) {
            0L -> this.size.toLong() - offset.toLong()
            1L -> readUInt64(offset + 8)
            else -> size32
        }
        if (size <= 0L || size > Int.MAX_VALUE) {
            return this.size - offset
        }
        return size.toInt()
    }

    private fun ByteArray.readUInt32(offset: Int): Long {
        if (offset < 0 || offset + 4 > size) return 0L
        return ((this[offset].toLong() and 0xffL) shl 24) or
            ((this[offset + 1].toLong() and 0xffL) shl 16) or
            ((this[offset + 2].toLong() and 0xffL) shl 8) or
            (this[offset + 3].toLong() and 0xffL)
    }

    private fun ByteArray.readUInt64(offset: Int): Long {
        if (offset < 0 || offset + 8 > size) return 0L
        var value = 0L
        for (index in 0 until 8) {
            value = (value shl 8) or (this[offset + index].toLong() and 0xffL)
        }
        return value
    }

    private fun ByteArray.readMp4BoxType(offset: Int): String {
        if (offset < 0 || offset + 4 > size) return ""
        return String(this, offset, 4, Charsets.US_ASCII)
    }

    private fun skipFully(bytesToSkip: Long) {
        var remaining = bytesToSkip
        val scratch = ByteArray(16 * 1024)
        while (remaining > 0L) {
            val read = read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
            if (read == C.RESULT_END_OF_INPUT) {
                throw IOException("TIDAL progressive stream ended before the requested position")
            }
            remaining -= read
        }
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

    override fun close() {
        prefetchFutures.values.forEach { it.cancel(true) }
        prefetchFutures.clear()
        prefetchExecutor?.shutdownNow()
        prefetchExecutor = null
        segmentUrls = emptyList()
        nextSegmentIndex = 0
        pendingBytes = ByteArray(0)
        pendingOffset = 0
        bytesRemaining = C.LENGTH_UNSET.toLong()
        currentUri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(
        private val httpClient: OkHttpClient
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = TidalProgressiveDashDataSource(httpClient)
    }
}
