package com.codetrio.spatialflow.data.innertube

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.codetrio.spatialflow.service.StreamingDiagnostics
import java.io.IOException
import java.io.InterruptedIOException
import kotlin.math.min

/**
 * Bounded-range DataSource that splits GoogleVideo HTTP media streams into bounded Range chunks
 * while passing direct lossless/CDN streams (e.g. workers.dev, Qobuz, Tidal, JioSaavn) through
 * over a single continuous HTTP/2 connection with 1-shot premature-EOF Range recovery.
 *
 * Uses InnerTubeX client-aligned chunk sizes (512 KB for ANDROID_VR/TVHTML5, 1 MB for other
 * GoogleVideo clients) and discovers unknown content lengths via Content-Range on the first 206.
 */
@OptIn(UnstableApi::class)
class ChunkedRangeDataSource(
    private val upstream: DataSource,
    private val defaultChunkBytes: Long = DEFAULT_CHUNK_SIZE,
    private val streamRefresher: ((Uri) -> Pair<Uri, Map<String, String>>?)? = null
) : BaseDataSource(true) {

    companion object {
        private const val TAG = "ChunkedRangeDataSource"
        const val VR_TV_CHUNK_SIZE: Long = 512 * 1024L       // 512 KB for ANDROID_VR / TVHTML5
        const val DEFAULT_CHUNK_SIZE: Long = 1024 * 1024L    // 1 MB for GoogleVideo
        const val LARGE_CDN_CHUNK_SIZE: Long = 2 * 1024 * 1024L // 2 MB for Lossless/FLAC CDNs

        internal fun shouldUseChunkedRange(host: String): Boolean =
            host.contains("googlevideo.com", ignoreCase = true)

        internal fun resolveChunkSize(uri: Uri, defaultChunkBytes: Long): Long {
            val host = uri.host.orEmpty()
            val client = runCatching { uri.getQueryParameter("c") }.getOrNull()
            return resolveChunkSize(host, client, defaultChunkBytes)
        }

        internal fun resolveChunkSize(host: String, clientParam: String?, defaultChunkBytes: Long): Long {
            if (!shouldUseChunkedRange(host)) {
                return maxOf(defaultChunkBytes, LARGE_CDN_CHUNK_SIZE)
            }
            val client = clientParam.orEmpty().uppercase()
            return if (client.startsWith("ANDROID_VR") || client.startsWith("TVHTML5")) {
                min(defaultChunkBytes, VR_TV_CHUNK_SIZE)
            } else {
                defaultChunkBytes
            }
        }

        internal fun computeKnownEnd(position: Long, specLength: Long, clen: Long?): Long? = when {
            specLength != C.LENGTH_UNSET.toLong() && clen != null -> min(position + specLength, clen)
            specLength != C.LENGTH_UNSET.toLong() -> position + specLength
            clen != null -> clen
            else -> null
        }

        internal fun shouldRetryAfterPrematureEof(bytesRemaining: Long, alreadyRetried: Boolean): Boolean =
            !alreadyRetried && bytesRemaining != 0L

        internal fun parseTotalFromHeaders(headers: Map<String, List<String>>): Long? {
            val contentRange = headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull() ?: return null
            val totalStr = contentRange.substringAfterLast('/', "").trim()
            return totalStr.toLongOrNull()?.takeIf { it > 0L }
        }

        internal fun isSameStreamShape(oldUri: Uri, newUri: Uri): Boolean {
            val oldItag = runCatching { oldUri.getQueryParameter("itag") }.getOrNull()
            val newItag = runCatching { newUri.getQueryParameter("itag") }.getOrNull()
            val oldClen = runCatching { oldUri.getQueryParameter("clen") }.getOrNull()
            val newClen = runCatching { newUri.getQueryParameter("clen") }.getOrNull()
            return isSameStreamShape(oldItag, oldClen, newItag, newClen)
        }

        internal fun isSameStreamShape(
            oldItag: String?,
            oldClen: String?,
            newItag: String?,
            newClen: String?
        ): Boolean {
            if (oldItag != null && newItag != null && oldItag != newItag) return false
            if (oldClen != null && newClen != null && oldClen != newClen) return false
            return true
        }
    }

    private var baseSpec: DataSpec? = null
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var chunkRemaining: Long = 0L
    private var activeChunkBytes: Long = defaultChunkBytes
    private var passthrough: Boolean = false
    private var passthroughCanRetry: Boolean = false
    private var passthroughRetried: Boolean = false
    private var isChunkOpen: Boolean = false
    private var opened: Boolean = false
    private var chunkIndex: Int = 0
    private var refreshedInSession: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        this.baseSpec = dataSpec
        this.currentPosition = dataSpec.position
        this.isChunkOpen = false
        this.chunkIndex = 0
        this.refreshedInSession = false
        this.passthroughCanRetry = false
        this.passthroughRetried = false
        transferInitializing(dataSpec)

        val uriStr = dataSpec.uri.toString()
        val isHttp = uriStr.startsWith("http://", ignoreCase = true) || uriStr.startsWith("https://", ignoreCase = true)
        if (!isHttp) {
            passthrough = true
            isChunkOpen = true
            val len = upstream.open(dataSpec)
            opened = true
            transferStarted(dataSpec)
            return len
        }

        val host = dataSpec.uri.host.orEmpty()
        if (!shouldUseChunkedRange(host)) {
            passthrough = true
            passthroughCanRetry = true
            val t0 = System.nanoTime() / 1_000_000L
            try {
                val len = try {
                    upstream.open(dataSpec)
                } catch (e: HttpDataSource.InvalidResponseCodeException) {
                    val refreshed = tryRefreshExpiredSpec(baseSpec ?: dataSpec, e) ?: throw e
                    upstream.open(refreshed)
                }
                bytesRemaining = when {
                    len >= 0L -> len
                    else -> dataSpec.length
                }
                isChunkOpen = true
                StreamingDiagnostics.onChunkEvent(
                    "PASSTHROUGH", (baseSpec ?: dataSpec).uri.host.orEmpty(), currentPosition, len,
                    (System.nanoTime() / 1_000_000L) - t0, "continuous"
                )
                opened = true
                transferStarted(dataSpec)
                return len
            } catch (e: Exception) {
                if (e !is InterruptedIOException) {
                    Log.w(TAG, "Passthrough open failed for ${host.ifBlank { "unknown" }}: ${e.message}")
                }
                closeQuietly()
                throw e
            }
        }

        activeChunkBytes = resolveChunkSize(dataSpec.uri, defaultChunkBytes)
        val clenFromStr = if (uriStr.contains("clen=")) {
            uriStr.substringAfter("clen=").substringBefore("&").toLongOrNull()
        } else null
        val clen = clenFromStr ?: runCatching { dataSpec.uri.getQueryParameter("clen")?.toLongOrNull() }.getOrNull()

        val knownEnd = computeKnownEnd(dataSpec.position, dataSpec.length, clen)

        if (knownEnd != null && knownEnd <= dataSpec.position) {
            bytesRemaining = 0L
            passthrough = false
            opened = true
            transferStarted(dataSpec)
            return 0L
        }

        if (knownEnd != null) {
            passthrough = false
            bytesRemaining = knownEnd - dataSpec.position
            openNextChunk()
            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        }

        // Unknown length: probe with first bounded Range chunk; learn total length from Content-Range
        passthrough = false
        bytesRemaining = C.LENGTH_UNSET.toLong()
        val probeSpec = dataSpec.buildUpon()
            .setPosition(currentPosition)
            .setLength(activeChunkBytes)
            .build()
        val t0 = System.nanoTime() / 1_000_000L
        try {
            try {
                upstream.open(probeSpec)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                val refreshed = tryRefreshExpiredSpec(baseSpec ?: dataSpec, e) ?: throw e
                val retryProbe = refreshed.buildUpon()
                    .setPosition(currentPosition)
                    .setLength(activeChunkBytes)
                    .build()
                upstream.open(retryProbe)
            }
            isChunkOpen = true
            chunkIndex++
            val discoveredTotal = parseTotalFromHeaders(upstream.responseHeaders)
            val elapsedMs = (System.nanoTime() / 1_000_000L) - t0
            if (discoveredTotal != null && discoveredTotal > currentPosition) {
                bytesRemaining = discoveredTotal - currentPosition
                chunkRemaining = min(activeChunkBytes, bytesRemaining)
                StreamingDiagnostics.onChunkEvent(
                    "PROBE_206", (baseSpec ?: dataSpec).uri.host.orEmpty(), currentPosition, chunkRemaining, elapsedMs,
                    "total=$discoveredTotal chunkSize=$activeChunkBytes"
                )
                opened = true
                transferStarted(dataSpec)
                return bytesRemaining
            }

            // Server did not return Content-Range (e.g., 200 OK without Range support); reopen unbounded passthrough
            runCatching { upstream.close() }
            isChunkOpen = false
            passthrough = true
            isChunkOpen = true
            val effectiveSpec = (baseSpec ?: dataSpec).let {
                if (it.position == currentPosition && it.length == dataSpec.length) it
                else it.buildUpon().setPosition(dataSpec.position).setLength(dataSpec.length).build()
            }
            val fullLen = upstream.open(effectiveSpec)
            StreamingDiagnostics.onChunkEvent(
                "PASSTHROUGH", effectiveSpec.uri.host.orEmpty(), currentPosition, fullLen,
                (System.nanoTime() / 1_000_000L) - t0, "no Content-Range"
            )
            opened = true
            transferStarted(dataSpec)
            return fullLen
        } catch (e: Exception) {
            if (e !is InterruptedIOException) {
                Log.w(TAG, "Upstream open failed for ${dataSpec.uri.host ?: "unknown"}: ${e.message}")
            }
            closeQuietly()
            throw e
        }
    }

    private fun tryRefreshExpiredSpec(spec: DataSpec, e: HttpDataSource.InvalidResponseCodeException): DataSpec? {
        if (refreshedInSession || (e.responseCode != 403 && e.responseCode != 410)) return null
        val refresher = streamRefresher ?: return null
        refreshedInSession = true
        val (newUri, newHeaders) = refresher(spec.uri) ?: return null
        if (!isSameStreamShape(spec.uri, newUri)) {
            Log.w(TAG, "Skipping mid-stream chunk swap: stream shape changed for ${newUri.host}")
            return null
        }
        val mergedHeaders = LinkedHashMap(spec.httpRequestHeaders).apply { putAll(newHeaders) }
        val updated = spec.buildUpon()
            .setUri(newUri)
            .setHttpRequestHeaders(mergedHeaders)
            .build()
        baseSpec = updated
        activeChunkBytes = resolveChunkSize(newUri, defaultChunkBytes)
        StreamingDiagnostics.onChunkEvent(
            "REFRESH_${e.responseCode}", newUri.host.orEmpty(), currentPosition, chunkRemaining, 0L,
            "swapped expired chunk URI"
        )
        return updated
    }

    private fun openNextChunk() {
        val base = baseSpec ?: return
        if (isChunkOpen) {
            try {
                upstream.close()
            } catch (_: Exception) {}
            isChunkOpen = false
        }

        val chunkSize = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            activeChunkBytes
        } else {
            min(activeChunkBytes, bytesRemaining)
        }
        if (chunkSize <= 0L) return

        val chunkSpec = base.buildUpon()
            .setPosition(currentPosition)
            .setLength(chunkSize)
            .build()

        val t0 = System.nanoTime() / 1_000_000L
        try {
            try {
                upstream.open(chunkSpec)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                val refreshed = tryRefreshExpiredSpec(base, e) ?: throw e
                val retrySpec = refreshed.buildUpon()
                    .setPosition(currentPosition)
                    .setLength(chunkSize)
                    .build()
                upstream.open(retrySpec)
            }
            chunkRemaining = chunkSize
            isChunkOpen = true
            chunkIndex++
            StreamingDiagnostics.onChunkEvent(
                "OPEN#$chunkIndex", (baseSpec ?: base).uri.host.orEmpty(), currentPosition, chunkSize,
                (System.nanoTime() / 1_000_000L) - t0
            )
        } catch (e: Exception) {
            if (e !is InterruptedIOException) {
                Log.w(TAG, "Failed opening chunk at $currentPosition (size $chunkSize): ${e.message}")
            }
            throw e
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (passthrough) {
            val t0 = System.nanoTime()
            val n = upstream.read(buffer, offset, length)
            StreamingDiagnostics.onReadSample(n, System.nanoTime() - t0)
            if (n > 0) {
                currentPosition += n
                if (bytesRemaining > 0L) bytesRemaining -= n
                bytesTransferred(n)
                return n
            }
            if (n == C.RESULT_END_OF_INPUT && passthroughCanRetry && bytesRemaining > 0L && !passthroughRetried) {
                passthroughRetried = true
                val base = baseSpec ?: return C.RESULT_END_OF_INPUT
                StreamingDiagnostics.onChunkEvent(
                    "PASSTHROUGH_EOF", base.uri.host.orEmpty(), currentPosition, bytesRemaining, 0L, "retrying range"
                )
                closeQuietly()
                val retrySpec = base.buildUpon()
                    .setPosition(currentPosition)
                    .setLength(bytesRemaining)
                    .build()
                val reopenedLen = upstream.open(retrySpec)
                isChunkOpen = true
                if (reopenedLen > 0L && bytesRemaining > 0L) {
                    bytesRemaining = min(bytesRemaining, reopenedLen)
                }
                val retryT0 = System.nanoTime()
                val retryRead = upstream.read(buffer, offset, length)
                StreamingDiagnostics.onReadSample(retryRead, System.nanoTime() - retryT0)
                if (retryRead == C.RESULT_END_OF_INPUT) {
                    throw IOException("Premature passthrough EOF at $currentPosition (remaining=$bytesRemaining)")
                }
                if (retryRead > 0) {
                    currentPosition += retryRead
                    if (bytesRemaining > 0L) bytesRemaining -= retryRead
                    bytesTransferred(retryRead)
                }
                return retryRead
            }
            return n
        }

        if (bytesRemaining == 0L) {
            return C.RESULT_END_OF_INPUT
        }

        if (chunkRemaining <= 0L) {
            openNextChunk()
            if (chunkRemaining <= 0L) return C.RESULT_END_OF_INPUT
        }

        val bytesToRead = min(length.toLong(), chunkRemaining).toInt()
        val t0 = System.nanoTime()
        val bytesRead = upstream.read(buffer, offset, bytesToRead)
        StreamingDiagnostics.onReadSample(bytesRead, System.nanoTime() - t0)

        if (bytesRead == C.RESULT_END_OF_INPUT) {
            if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
            // Premature mid-chunk EOF: retry opening at currentPosition once, otherwise throw IOException
            // so CacheDataSource does not store a truncated content length.
            StreamingDiagnostics.onChunkEvent(
                "PREMATURE_EOF", baseSpec?.uri?.host.orEmpty(), currentPosition, chunkRemaining, 0L
            )
            openNextChunk()
            val retryT0 = System.nanoTime()
            val retryRead = upstream.read(buffer, offset, min(length.toLong(), chunkRemaining).toInt())
            StreamingDiagnostics.onReadSample(retryRead, System.nanoTime() - retryT0)
            if (retryRead == C.RESULT_END_OF_INPUT) {
                throw IOException("Premature EOF at $currentPosition (remaining=$bytesRemaining)")
            }
            if (retryRead > 0) {
                currentPosition += retryRead
                if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= retryRead
                chunkRemaining -= retryRead
                bytesTransferred(retryRead)
            }
            return retryRead
        }

        if (bytesRead > 0) {
            currentPosition += bytesRead
            if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= bytesRead
            chunkRemaining -= bytesRead
            bytesTransferred(bytesRead)
        }
        return bytesRead
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    private fun closeQuietly() {
        if (isChunkOpen) {
            try {
                upstream.close()
            } catch (_: Exception) {}
            isChunkOpen = false
        }
    }

    override fun close() {
        closeQuietly()
        baseSpec = null
        currentPosition = 0L
        bytesRemaining = C.LENGTH_UNSET.toLong()
        chunkRemaining = 0L
        passthrough = false
        passthroughCanRetry = false
        passthroughRetried = false
        refreshedInSession = false
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkBytes: Long = DEFAULT_CHUNK_SIZE,
        private val streamRefresher: ((Uri) -> Pair<Uri, Map<String, String>>?)? = null
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return ChunkedRangeDataSource(upstreamFactory.createDataSource(), chunkBytes, streamRefresher)
        }
    }
}
