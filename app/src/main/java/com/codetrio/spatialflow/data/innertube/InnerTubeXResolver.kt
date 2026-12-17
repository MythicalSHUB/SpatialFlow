package com.codetrio.spatialflow.data.innertube

import android.util.LruCache
import com.codetrio.spatialflow.data.innertube.BitChordCompat.nowMs
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap

/** YouTube stream extraction through InnerTubeX's live-benchmarked client catalog and cipher tiers. */
object InnerTubeXResolver {

    private const val TAG = "InnerTubeXResolver"

    class Extracted(
        val videoId: String,
        val url: String,
        val kbps: Int,
        val mimeType: String,
        val loudnessDb: Double?,
        val clientName: String,
        val profileId: String,
        val headers: Map<String, String>,
    )

    var debugLogging: Boolean
        get() = InnerTubeBase.debugLogging
        set(value) { InnerTubeBase.debugLogging = value }

    val okHttpClient: OkHttpClient
        get() = InnerTubeBase.okHttpClient

    private val extractor get() = InnerTubeBase.extractor
    private val cipherService get() = InnerTubeBase.cipherService

    private val minted = LruCache<String, Extracted>(MAX_REMEMBERED)
    private val lastProfileForVideo = ConcurrentHashMap<String, String>()
    private val excluded = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    class VideoStream(
        val videoId: String,
        val url: String,
        val width: Int,
        val height: Int,
        val mimeType: String,
        val headers: Map<String, String>,
        val heights: List<Int>,
        val profileId: String,
    ) {
        val aspect: Float get() = if (height > 0) width.toFloat() / height else 0f
    }

    suspend fun extractAudio(
        videoId: String,
        preferOpus: Boolean = true,
        isDataSaver: Boolean = false,
        skipClients: Set<String> = emptySet(),
    ): Extracted? {
        if (!InnerTubeBase.isInitialized) return null
        val quality = when {
            isDataSaver -> AudioQuality.LOW
            preferOpus -> AudioQuality.HIGH
            else -> AudioQuality.MP4
        }
        val stream = extractLogged(
            videoId = videoId,
            hints = ContentHints(wantVideo = false)
                .withStreamCapabilities(
                    allowHls = false,
                    allowSabr = false,
                    allowBoundedRange = true,
                    allowProgressive = true,
                ),
            quality = quality,
            skipClients = skipClients,
        ) ?: return null

        val url = stream.audioUrl
        if (url.isBlank()) return null
        val kbps = (stream.bitrate ?: 0) / 1000
        val mime = stream.mimeType.orEmpty()
        val result = Extracted(
            videoId = videoId,
            url = url,
            kbps = kbps,
            mimeType = mime,
            loudnessDb = stream.loudnessDb,
            clientName = stream.clientName.orEmpty(),
            profileId = stream.profileId,
            headers = stream.headers,
        )
        minted.put(url, result)
        lastProfileForVideo[videoId] = stream.profileId
        AppTrackLog.d(
            TAG,
            "audio: ${kbps}kbps $mime via ${stream.profileId} (client=${result.clientName})",
            about = videoId,
        )
        return result
    }

    suspend fun extractVideo(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String> = emptySet(),
        ageRestricted: Boolean = false,
    ): VideoStream? {
        if (!InnerTubeBase.isInitialized) return null
        val stream = extractLogged(
            videoId = videoId,
            hints = ContentHints(
                isAgeRestricted = true.takeIf { ageRestricted },
                wantVideo = true,
                maxVideoHeight = maxHeight,
            ).withStreamCapabilities(
                allowHls = false,
                allowSabr = false,
                allowBoundedRange = true,
                allowProgressive = true,
                allowWebmVideo = true,
            ),
            quality = AudioQuality.LOW,
            skipClients = skipClients,
        ) ?: return null

        val url = stream.videoUrl ?: return null
        val width = stream.videoWidth ?: 0
        val height = stream.videoHeight ?: 0
        val mime = stream.videoMimeType.orEmpty()
        minted.put(
            url,
            Extracted(
                videoId = videoId,
                url = url,
                kbps = (stream.bitrate ?: 0) / 1000,
                mimeType = mime,
                loudnessDb = stream.loudnessDb,
                clientName = stream.clientName.orEmpty(),
                profileId = stream.profileId,
                headers = stream.headers,
            )
        )
        AppTrackLog.d(
            TAG,
            "video: ${width}x$height $mime ${stream.videoCodecs.orEmpty()} via ${stream.profileId}" +
                if (ageRestricted) " (age-restricted)" else "",
            about = videoId,
        )
        return VideoStream(
            videoId = videoId,
            url = url,
            width = width,
            height = height,
            mimeType = mime,
            headers = stream.headers,
            heights = (stream.availableVideoHeights.orEmpty() + height)
                .filter { it > 0 }
                .distinct()
                .sortedDescending(),
            profileId = stream.profileId,
        )
    }

    private suspend fun extractLogged(
        videoId: String,
        hints: ContentHints,
        quality: AudioQuality,
        skipClients: Set<String>,
    ) = try {
        extractor.extract(
            videoId = videoId,
            hints = hints,
            excludedClients = excludedFor(videoId) + skipClients,
            audioQuality = quality,
            clientPlaybackNonce = generateClientPlaybackNonce(),
        )
    } catch (e: StreamResolveException) {
        val attempts = e.diagnostics?.attempts
            ?.joinToString(", ") { "${it.clientName}=${it.outcome}" }
            .orEmpty()
        val authWatch = e.diagnostics?.usedAuthenticatedWatchPage
        AppTrackLog.w(
            TAG,
            "extract failed reason=${e.reason} authWatch=$authWatch attempts=[$attempts]",
            about = videoId,
        )
        throw StreamResolveException(
            e.reason,
            "${e.message} [${e.reason}${if (attempts.isNotEmpty()) ": $attempts" else ""}]",
            e,
            e.diagnostics,
        )
    }

    fun onVideoRefused() {
        InnerTubeBase.launchIo { runCatching { cipherService.refreshAfterStreamRejection() } }
    }

    val sessionGeneration: StateFlow<Int>
        get() = InnerTubeBase.sessionGeneration

    fun headersFor(url: String): Map<String, String>? =
        minted.get(url)?.headers ?: findMintedByNormalizedUrl(url)?.headers

    fun onRefused(url: String): String? {
        val refused = minted.remove(url) ?: findMintedByNormalizedUrl(url)?.also { entry ->
            minted.snapshot().forEach { (k, v) -> if (v === entry) minted.remove(k) }
        } ?: return null
        exclude(refused.videoId, refused.profileId)
        InnerTubeBase.launchIo { runCatching { cipherService.refreshAfterStreamRejection() } }
        return refused.videoId
    }

    fun refreshExpiredStreamSync(failedUrl: String): Pair<android.net.Uri, Map<String, String>>? {
        val videoId = onRefused(failedUrl) ?: return null
        val refreshed = runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(4500L) {
                extractAudio(videoId = videoId)
            }
        } ?: return null
        return android.net.Uri.parse(refreshed.url) to refreshed.headers
    }

    private fun findMintedByNormalizedUrl(url: String): Extracted? {
        val normalized = stripVolatileRangeParams(url)
        return minted.snapshot().entries.firstOrNull { (key, _) ->
            key == url || stripVolatileRangeParams(key) == normalized
        }?.value
    }

    private fun stripVolatileRangeParams(url: String): String =
        url.replace(Regex("([?&])(range|rn)=[^&]*"), "$1")
            .replace("?&", "?")
            .replace("&&", "&")
            .trimEnd('?', '&')

    fun exclude(videoId: String, profileId: String) {
        AppTrackLog.w(TAG, "InnerTubeX: $profileId refused $videoId; skipping it for this track", about = videoId)
        excluded.getOrPut(videoId) { ConcurrentHashMap() }[profileId] = nowMs() + EXCLUDE_MS
    }

    fun invalidateVideo(videoId: String) {
        lastProfileForVideo.remove(videoId)?.let { profileId ->
            exclude(videoId, profileId)
        }
        minted.snapshot().forEach { (url, item) ->
            if (item.videoId == videoId) minted.remove(url)
        }
    }

    fun onSessionChanged() {
        excluded.clear()
        minted.evictAll()
        if (InnerTubeBase.isInitialized) InnerTubeBase.warm(0)
    }

    private fun excludedFor(videoId: String): Set<String> {
        val entries = excluded[videoId] ?: return emptySet()
        val now = nowMs()
        entries.entries.removeAll { it.value <= now }
        return entries.keys.toSet()
    }

    private const val EXCLUDE_MS = 10 * 60 * 1000L
    private const val MAX_REMEMBERED = 64
}
