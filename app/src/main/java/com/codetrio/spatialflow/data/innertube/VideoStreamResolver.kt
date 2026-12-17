package com.codetrio.spatialflow.data.innertube

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.codetrio.spatialflow.domain.error.DataError
import com.codetrio.spatialflow.domain.error.Result
import com.google.gson.JsonParser
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.statement.bodyAsText
import kotlin.coroutines.cancellation.CancellationException

/**
 * Data class holding resolved video stream details and quality options.
 */
data class VideoStreamInfo(
    val videoId: String,
    val streamUrl: String,
    val availableHeights: List<Int>,
    val selectedHeight: Int?,
    val mimeType: String = "video/mp4",
    val captionTracks: List<VideoCaptionTrack> = emptyList(),
    val headers: Map<String, String> = emptyMap()
)

data class VideoCaptionTrack(
    val languageCode: String,
    val name: String,
    val url: String
)

/**
 * High-performance resolver for YouTube Video streams backed by InnerTubeX.
 * Results are cached with a 45-minute TTL.
 */
object VideoStreamResolver {
    private const val TAG = "VideoStreamResolver"
    private const val CACHE_TTL_MS = 45 * 60 * 1000L // 45 minutes

    private data class CachedVideoStream(
        val info: VideoStreamInfo,
        val timestamp: Long
    )

    private data class CachedPlayerResponse(
        val playerObj: com.google.gson.JsonObject,
        val timestamp: Long
    )

    private val videoCache = LruCache<String, CachedVideoStream>(64)
    private val castVideoCache = LruCache<String, CachedVideoStream>(64)
    private val playerResponseCache = LruCache<String, CachedPlayerResponse>(16)

    internal enum class CastVideoPick {
        PROGRESSIVE,
        HLS
    }

    internal fun pickPreferredCastQualityMode(
        maxHeight: Int,
        bestProgressiveHeight: Int?,
        hasHls: Boolean,
        preferProgressiveOnly: Boolean
    ): CastVideoPick {
        if (preferProgressiveOnly && bestProgressiveHeight != null) return CastVideoPick.PROGRESSIVE
        if (maxHeight < 720 && bestProgressiveHeight != null) return CastVideoPick.PROGRESSIVE
        if ((bestProgressiveHeight ?: 0) >= 720) return CastVideoPick.PROGRESSIVE
        if (hasHls) return CastVideoPick.HLS
        return CastVideoPick.PROGRESSIVE
    }

    /**
     * Resolves a single-URL muxed audio+video stream (HD progressive MP4 or adaptive HLS manifest)
     * suitable for Chromecast / Google TV receivers. Never selects video-only adaptive DASH tracks,
     * which play silently on Cast receivers.
     *
     * Priority when [preferredHeight] >= 720 (or Auto):
     *  1. HD progressive muxed MP4 (>= 720p, e.g. itag 22)
     *  2. Adaptive HD/FHD HLS manifest (`hlsManifestUrl` from IOS/VISIONOS up to 1080p)
     *  3. Standard progressive muxed MP4 fallback (360p/480p)
     */
    suspend fun resolveCastMuxedVideoStream(
        videoId: String,
        preferredHeight: Int? = null,
        preferProgressiveOnly: Boolean = false
    ): VideoStreamInfo? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null

        val maxHeight = preferredHeight ?: 1080
        val cacheKey = "cast|$videoId|$maxHeight|prog=$preferProgressiveOnly"
        val cached = castVideoCache.get(cacheKey)
        if (cached != null && (System.currentTimeMillis() - cached.timestamp < CACHE_TTL_MS)) {
            return@withContext cached.info
        }

        var progressiveCandidate: VideoStreamInfo? = null
        var hlsCandidate: VideoStreamInfo? = null
        var cachedPlayerCaptions: List<VideoCaptionTrack> = emptyList()

        // 1. Inspect cached or fresh playerVideo response for progressive `formats` or HLS
        try {
            val cachedPlayer = playerResponseCache.get(videoId)
            val playerObj = if (cachedPlayer != null && (System.currentTimeMillis() - cachedPlayer.timestamp < CACHE_TTL_MS)) {
                cachedPlayer.playerObj
            } else {
                val fresh = fetchPlayerJson(YouTubeClient.ANDROID_VR_1_65_10, videoId)
                if (fresh.has("streamingData")) {
                    playerResponseCache.put(videoId, CachedPlayerResponse(fresh, System.currentTimeMillis()))
                }
                fresh
            }
            cachedPlayerCaptions = extractCaptionsFromPlayerObj(playerObj)
            progressiveCandidate = resolveCastProgressiveFromPlayerObj(videoId, playerObj, maxHeight, cachedPlayerCaptions)
            hlsCandidate = resolveCastHlsFromPlayerObj(videoId, playerObj, maxHeight, cachedPlayerCaptions)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "InnerTube playerVideo lookup for Cast failed ($videoId): ${e.message}")
        }

        // 2. If progressive is absent or blurry (< 720p, e.g. itag 18 360p) and HD is wanted,
        //    fetch Apple IOS / VISIONOS `hlsManifestUrl` for 720p-1080p adaptive muxed streaming.
        if (!preferProgressiveOnly &&
            maxHeight >= 720 &&
            (progressiveCandidate?.selectedHeight ?: 0) < 720 &&
            hlsCandidate == null
        ) {
            try {
                val hlsObj = fetchPlayerJson(YouTubeClient.IOS, videoId)
                hlsCandidate = resolveCastHlsFromPlayerObj(
                    videoId,
                    hlsObj,
                    maxHeight,
                    cachedPlayerCaptions.ifEmpty { extractCaptionsFromPlayerObj(hlsObj) }
                )
                if (progressiveCandidate == null) {
                    progressiveCandidate = resolveCastProgressiveFromPlayerObj(videoId, hlsObj, maxHeight, cachedPlayerCaptions)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "InnerTubeX IOS Cast HLS failed ($videoId): ${e.message}")
            }
        }

        val pick = pickPreferredCastQualityMode(
            maxHeight = maxHeight,
            bestProgressiveHeight = progressiveCandidate?.selectedHeight,
            hasHls = hlsCandidate != null,
            preferProgressiveOnly = preferProgressiveOnly
        )
        val chosen = when (pick) {
            CastVideoPick.HLS -> hlsCandidate ?: progressiveCandidate
            CastVideoPick.PROGRESSIVE -> progressiveCandidate ?: hlsCandidate
        }

        if (chosen != null) {
            castVideoCache.put(cacheKey, CachedVideoStream(chosen, System.currentTimeMillis()))
        }
        chosen
    }

    private fun resolveCastProgressiveFromPlayerObj(
        videoId: String,
        playerObj: com.google.gson.JsonObject,
        maxHeight: Int,
        captions: List<VideoCaptionTrack>
    ): VideoStreamInfo? {
        val streamingData = playerObj.getAsJsonObject("streamingData") ?: return null
        val muxedArray = streamingData.getAsJsonArray("formats") ?: return null

        val candidates = mutableListOf<Triple<Int, String, com.google.gson.JsonObject>>()
        muxedArray.forEach { elem ->
            if (!elem.isJsonObject) return@forEach
            val obj = elem.asJsonObject
            val mime = obj.get("mimeType")?.asString.orEmpty()
            if (!mime.startsWith("video/")) return@forEach
            val height = obj.get("height")?.asInt ?: return@forEach
            if (height !in 144..2160) return@forEach
            val url = extractUrlFromFormat(videoId, obj) ?: return@forEach
            if (url.startsWith("http://") || url.startsWith("https://")) {
                candidates.add(Triple(height, url, obj))
            }
        }
        if (candidates.isEmpty()) return null

        val heights = candidates.map { it.first }.distinct().sorted()
        val chosenHeight = heights.filter { it <= maxHeight }.maxOrNull() ?: heights.first()
        val matching = candidates.filter { it.first == chosenHeight }
        val chosen = matching.firstOrNull {
            val mime = it.third.get("mimeType")?.asString.orEmpty()
            mime.contains("mp4", ignoreCase = true) || mime.contains("avc1", ignoreCase = true)
        } ?: matching.first()
        val rawMime = chosen.third.get("mimeType")?.asString.orEmpty()
        val resolvedMime = if (rawMime.contains("webm", ignoreCase = true)) "video/webm" else "video/mp4"
        return VideoStreamInfo(
            videoId = videoId,
            streamUrl = chosen.second,
            availableHeights = heights,
            selectedHeight = chosenHeight,
            mimeType = resolvedMime,
            captionTracks = captions
        )
    }

    private fun resolveCastHlsFromPlayerObj(
        videoId: String,
        playerObj: com.google.gson.JsonObject,
        maxHeight: Int,
        captions: List<VideoCaptionTrack>
    ): VideoStreamInfo? {
        val streamingData = playerObj.getAsJsonObject("streamingData") ?: return null
        val hlsManifest = streamingData.get("hlsManifestUrl")?.asString
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: return null
        return VideoStreamInfo(
            videoId = videoId,
            streamUrl = hlsManifest,
            availableHeights = listOf(360, 480, 720, 1080),
            selectedHeight = maxHeight.coerceIn(720, 1080),
            mimeType = "application/x-mpegURL",
            captionTracks = captions
        )
    }

    private suspend fun fetchPlayerJson(client: YouTubeClient, videoId: String): com.google.gson.JsonObject {
        val text = InnerTubeBase.innerTube.player(client, videoId).bodyAsText()
        return JsonParser.parseString(text).asJsonObject
    }

    private fun extractCaptionsFromPlayerObj(playerObj: com.google.gson.JsonObject): List<VideoCaptionTrack> {
        val captions = mutableListOf<VideoCaptionTrack>()
        try {
            val captionTracks = playerObj.getAsJsonObject("captions")
                ?.getAsJsonObject("playerCaptionsTracklistRenderer")
                ?.getAsJsonArray("captionTracks")
            captionTracks?.forEach {
                val cObj = it.asJsonObject
                val rawUrl = cObj.get("baseUrl")?.asString
                val lang = cObj.get("languageCode")?.asString
                val name = cObj.getAsJsonObject("name")
                    ?.getAsJsonArray("runs")?.get(0)?.asJsonObject?.get("text")?.asString ?: lang
                if (!rawUrl.isNullOrBlank() && !lang.isNullOrBlank()) {
                    val url = if (rawUrl.contains("timedtext") && !rawUrl.contains("fmt=")) {
                        "${rawUrl}${if (rawUrl.contains("?")) "&" else "?"}fmt=vtt"
                    } else {
                        rawUrl
                    }
                    captions.add(VideoCaptionTrack(languageCode = lang, name = name ?: lang, url = url))
                }
            }
        } catch (_: Exception) {}
        return captions
    }

    suspend fun resolveVideoStream(
        videoId: String,
        preferredHeight: Int? = null
    ): Result<VideoStreamInfo, DataError.Network> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext Result.Error(DataError.Network.BAD_REQUEST)

        val cacheKey = "$videoId|${preferredHeight ?: "auto"}"
        val cached = videoCache.get(cacheKey)
        if (cached != null) {
            if (System.currentTimeMillis() - cached.timestamp < CACHE_TTL_MS && cached.info.availableHeights.isNotEmpty()) {
                return@withContext Result.Success(cached.info)
            } else {
                videoCache.remove(cacheKey)
            }
        }

        // 1. Primary: InnerTubeXResolver (BitChord's exact multi-client extraction ladder: 4K 2160p, 2K 1440p, 1080p, 720p)
        try {
            val itxStream = InnerTubeXResolver.extractVideo(
                videoId = videoId,
                maxHeight = preferredHeight ?: 2160
            )
            if (itxStream != null && itxStream.heights.isNotEmpty()) {
                val heights = itxStream.heights.sorted()
                val selectedHeight = itxStream.height
                val resInfo = VideoStreamInfo(
                    videoId = videoId,
                    streamUrl = itxStream.url,
                    availableHeights = heights,
                    selectedHeight = selectedHeight,
                    mimeType = itxStream.mimeType,
                    captionTracks = emptyList(),
                    headers = itxStream.headers
                )
                videoCache.put(cacheKey, CachedVideoStream(resInfo, System.currentTimeMillis()))
                Log.i(TAG, "InnerTubeX resolved video stream: ${itxStream.width}x${itxStream.height} via ${itxStream.profileId}")
                return@withContext Result.Success(resInfo)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "InnerTubeX video extraction failed for $videoId: ${e.message}")
        }

        // 2. Secondary: Direct InnerTubeX player fallback
        try {
            val resolved = resolveFromInnerTube(videoId, preferredHeight)
            if (resolved != null && resolved.availableHeights.isNotEmpty()) {
                videoCache.put(cacheKey, CachedVideoStream(resolved, System.currentTimeMillis()))
                return@withContext Result.Success(resolved)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "InnerTubeX player video fallback failed for $videoId: ${e.message}")
        }

        Result.Error(DataError.Network.NOT_FOUND)
    }

    fun invalidateVideoStream(videoId: String) {
        if (videoId.isBlank()) return
        videoCache.snapshot().keys.filter { it.startsWith("$videoId|") }.forEach { videoCache.remove(it) }
        InnerTubeXResolver.invalidateVideo(videoId)
    }

    private suspend fun resolveFromInnerTube(
        videoId: String,
        preferredHeight: Int?
    ): VideoStreamInfo? {
        val cachedPlayer = playerResponseCache.get(videoId)
        val playerObj = if (cachedPlayer != null && (System.currentTimeMillis() - cachedPlayer.timestamp < CACHE_TTL_MS)) {
            cachedPlayer.playerObj
        } else {
            val fresh = fetchPlayerJson(YouTubeClient.ANDROID_VR_1_65_10, videoId)
            if (fresh.has("streamingData")) {
                playerResponseCache.put(videoId, CachedPlayerResponse(fresh, System.currentTimeMillis()))
            }
            fresh
        }

        val streamingData = playerObj.getAsJsonObject("streamingData") ?: return null

        val formatsArray = mutableListOf<com.google.gson.JsonObject>()
        streamingData.getAsJsonArray("adaptiveFormats")?.forEach {
            if (it.isJsonObject) formatsArray.add(it.asJsonObject)
        }
        streamingData.getAsJsonArray("formats")?.forEach {
            if (it.isJsonObject) formatsArray.add(it.asJsonObject)
        }

        // Filter only video streams (support both direct URLs and ciphered streams)
        val videoFormats = formatsArray.filter { obj ->
            val mime = obj.get("mimeType")?.asString.orEmpty()
            mime.startsWith("video/") && (obj.has("url") || obj.has("signatureCipher") || obj.has("cipher"))
        }

        if (videoFormats.isEmpty()) return null

        // Map formats to extractable URLs and heights to ensure every advertised height can ACTUALLY be played
        val playableFormats = videoFormats.mapNotNull { obj ->
            val h = obj.get("height")?.asInt ?: return@mapNotNull null
            if (h !in 144..4320) return@mapNotNull null
            val url = extractUrlFromFormat(videoId, obj) ?: return@mapNotNull null
            Triple(h, url, obj)
        }

        if (playableFormats.isEmpty()) return null

        val heights = playableFormats.map { it.first }.distinct().sorted()

        val selectedHeight = if (preferredHeight != null) {
            heights.filter { it <= preferredHeight }.maxOrNull() ?: heights.first()
        } else {
            val isUnmetered = runCatching {
                com.codetrio.spatialflow.util.QualityModeSelector.isWifiOrUnmetered(
                    com.codetrio.spatialflow.SpatialFlowApplication.instance
                )
            }.getOrDefault(true)
            if (isUnmetered) {
                heights.last()
            } else {
                heights.filter { it <= 720 }.maxOrNull() ?: heights.first()
            }
        }

        val matchingFormats = playableFormats.filter { it.first == selectedHeight }

        // Codec selection priority:
        // For resolutions > 1080p, pick VP9 for universal hardware decoding.
        val chosen = if (selectedHeight > 1080) {
            matchingFormats.firstOrNull {
                it.third.get("mimeType")?.asString?.contains("vp9", ignoreCase = true) == true
            } ?: matchingFormats.firstOrNull {
                it.third.get("mimeType")?.asString?.contains("av01", ignoreCase = true) == true
            } ?: matchingFormats.firstOrNull() ?: playableFormats.first()
        } else {
            matchingFormats.firstOrNull {
                it.third.get("mimeType")?.asString?.contains("avc1", ignoreCase = true) == true
            } ?: matchingFormats.firstOrNull {
                it.third.get("mimeType")?.asString?.contains("vp9", ignoreCase = true) == true
            } ?: matchingFormats.firstOrNull {
                val mime = it.third.get("mimeType")?.asString.orEmpty()
                mime.contains("mp4", ignoreCase = true) && !mime.contains("av01", ignoreCase = true)
            } ?: matchingFormats.firstOrNull() ?: playableFormats.first()
        }

        val streamUrl = chosen.second
        val mimeType = if (chosen.third.get("mimeType")?.asString?.contains("webm", ignoreCase = true) == true) {
            "video/webm"
        } else {
            "video/mp4"
        }

        val captions = mutableListOf<VideoCaptionTrack>()
        try {
            val captionTracks = playerObj.getAsJsonObject("captions")
                ?.getAsJsonObject("playerCaptionsTracklistRenderer")
                ?.getAsJsonArray("captionTracks")

            captionTracks?.forEach {
                val cObj = it.asJsonObject
                val rawUrl = cObj.get("baseUrl")?.asString
                val lang = cObj.get("languageCode")?.asString
                val name = cObj.getAsJsonObject("name")
                ?.getAsJsonArray("runs")?.get(0)?.asJsonObject?.get("text")?.asString ?: lang

                if (!rawUrl.isNullOrBlank() && !lang.isNullOrBlank()) {
                    val url = if (rawUrl.contains("timedtext") && !rawUrl.contains("fmt=")) {
                        "${rawUrl}${if (rawUrl.contains("?")) "&" else "?"}fmt=vtt"
                    } else {
                        rawUrl
                    }
                    captions.add(VideoCaptionTrack(languageCode = lang, name = name ?: lang, url = url))
                }
            }
        } catch (_: Exception) {}

        val resultInfo = VideoStreamInfo(
            videoId = videoId,
            streamUrl = streamUrl,
            availableHeights = heights,
            selectedHeight = selectedHeight,
            mimeType = mimeType,
            captionTracks = captions
        )

        // Pre-cache other available heights for instantaneous (0ms) resolution switches
        val now = System.currentTimeMillis()
        heights.forEach { h ->
            if (h != selectedHeight) {
                val hFormats = playableFormats.filter { it.first == h }
                val hChosen = hFormats.firstOrNull {
                    it.third.get("mimeType")?.asString?.contains("avc1", ignoreCase = true) == true
                } ?: hFormats.firstOrNull {
                    it.third.get("mimeType")?.asString?.contains("vp9", ignoreCase = true) == true
                } ?: hFormats.firstOrNull()
                if (hChosen != null) {
                    val hMime = if (hChosen.third.get("mimeType")?.asString?.contains("webm", ignoreCase = true) == true) "video/webm" else "video/mp4"
                    videoCache.put("$videoId|$h", CachedVideoStream(
                        VideoStreamInfo(
                            videoId = videoId,
                            streamUrl = hChosen.second,
                            availableHeights = heights,
                            selectedHeight = h,
                            mimeType = hMime,
                            captionTracks = captions
                        ),
                        now
                    ))
                }
            }
        }

        return resultInfo
    }

    private fun extractUrlFromFormat(videoId: String, format: com.google.gson.JsonObject): String? {
        if (format.has("url")) {
            val u = format.get("url")?.asString
            if (!u.isNullOrBlank()) return u
        }
        return null
    }

    private fun parseQueryString(query: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (param in query.split("&")) {
            val pair = param.split("=", limit = 2)
            if (pair.size == 2) {
                val key = java.net.URLDecoder.decode(pair[0], "UTF-8")
                val value = java.net.URLDecoder.decode(pair[1], "UTF-8")
                result[key] = value
            }
        }
        return result
    }

    private fun parseHeight(resolution: String?): Int? {
        if (resolution == null) return null
        val match = Regex("""(\d{3,4})""").find(resolution)
        return match?.groupValues?.get(1)?.toIntOrNull()
    }

    suspend fun resolveAdaptiveVideoStreams(videoId: String): com.codetrio.spatialflow.service.video.VideoStreams? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val cachedPlayer = playerResponseCache.get(videoId)
        val playerObj = if (cachedPlayer != null && (System.currentTimeMillis() - cachedPlayer.timestamp < CACHE_TTL_MS)) {
            cachedPlayer.playerObj
        } else {
            val fresh = fetchPlayerJson(YouTubeClient.ANDROID_VR_1_65_10, videoId)
            if (fresh.has("streamingData")) {
                playerResponseCache.put(videoId, CachedPlayerResponse(fresh, System.currentTimeMillis()))
            }
            fresh
        }

        val streamingData = playerObj.getAsJsonObject("streamingData") ?: return@withContext null
        val formatsArray = mutableListOf<com.google.gson.JsonObject>()
        streamingData.getAsJsonArray("adaptiveFormats")?.forEach {
            if (it.isJsonObject) formatsArray.add(it.asJsonObject)
        }
        streamingData.getAsJsonArray("formats")?.forEach {
            if (it.isJsonObject) formatsArray.add(it.asJsonObject)
        }

        val parsedTracks = formatsArray.mapNotNull { obj ->
            val itag = obj.get("itag")?.asInt ?: return@mapNotNull null
            val mime = obj.get("mimeType")?.asString.orEmpty()
            if (!mime.startsWith("video/")) return@mapNotNull null
            val width = obj.get("width")?.asInt ?: return@mapNotNull null
            val height = obj.get("height")?.asInt ?: return@mapNotNull null
            if (width <= 0 || height <= 0) return@mapNotNull null
            val bitrate = obj.get("bitrate")?.asInt ?: (obj.get("averageBitrate")?.asInt ?: 1)
            val fps = obj.get("fps")?.asInt ?: 30
            val codecs = com.codetrio.spatialflow.service.video.parseCodecs(mime)
            val url = extractUrlFromFormat(videoId, obj) ?: return@mapNotNull null

            val initRange = obj.getAsJsonObject("initRange")?.let {
                val start = it.get("start")?.asLong ?: return@let null
                val end = it.get("end")?.asLong ?: return@let null
                start..end
            }
            val indexRange = obj.getAsJsonObject("indexRange")?.let {
                val start = it.get("start")?.asLong ?: return@let null
                val end = it.get("end")?.asLong ?: return@let null
                start..end
            }
            val contentLength = obj.get("contentLength")?.asLong

            com.codetrio.spatialflow.service.video.VideoTrack(
                itag = itag,
                url = url,
                mimeType = mime.substringBefore(';').trim(),
                codecs = codecs,
                width = width,
                height = height,
                fps = fps,
                bitrate = bitrate,
                initRange = initRange,
                indexRange = indexRange,
                contentLength = contentLength
            )
        }

        if (parsedTracks.isEmpty()) return@withContext null

        val family = com.codetrio.spatialflow.service.video.pickVideoFamily(parsedTracks)
        if (family.isEmpty()) return@withContext null

        val sharpTracks = com.codetrio.spatialflow.service.video.pickSharpFamily(parsedTracks, family.last().shortSide)

        val durationMs = streamingData.getAsJsonArray("adaptiveFormats")?.firstNotNullOfOrNull {
            it.asJsonObject.get("approxDurationMs")?.asLong
        } ?: (playerObj.getAsJsonObject("videoDetails")?.get("lengthSeconds")?.asLong?.times(1000L) ?: 0L)

        val expiresInSeconds = streamingData.get("expiresInSeconds")?.asLong ?: 21600L

        val firstUrl = family.firstOrNull()?.url.orEmpty()
        val headers = when {
            firstUrl.contains("c=ANDROID_VR") || firstUrl.contains("c=ANDROID") -> mapOf(
                "User-Agent" to YouTubeClient.ANDROID_VR_1_65_10.userAgent
            )
            firstUrl.contains("c=IOS") -> mapOf(
                "User-Agent" to YouTubeClient.IOS.userAgent
            )
            else -> mapOf(
                "User-Agent" to YouTubeClient.USER_AGENT_WEB,
                "Referer" to "https://www.youtube.com/"
            )
        }

        com.codetrio.spatialflow.service.video.VideoStreams(
            videoId = videoId,
            tracks = family,
            headers = headers,
            expiresAtMs = System.currentTimeMillis() + (expiresInSeconds * 1000L),
            durationMs = durationMs,
            sharpTracks = sharpTracks
        )
    }

    fun clearCache(videoId: String? = null) {
        if (videoId != null) {
            playerResponseCache.remove(videoId)
            videoCache.remove("$videoId|auto")
            listOf(2160, 1440, 1080, 720, 480, 360, 240, 144).forEach { h ->
                videoCache.remove("$videoId|$h")
                castVideoCache.remove("cast|$videoId|$h|prog=false")
                castVideoCache.remove("cast|$videoId|$h|prog=true")
            }
        } else {
            playerResponseCache.evictAll()
            videoCache.evictAll()
            castVideoCache.evictAll()
        }
    }
}

