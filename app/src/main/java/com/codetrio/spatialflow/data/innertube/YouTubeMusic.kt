@file:OptIn(DelicateCoroutinesApi::class)
@file:Suppress("DeferredResultUnused")

package com.codetrio.spatialflow.data.innertube

import android.util.Log
import android.util.LruCache
import com.codetrio.spatialflow.data.network.NetworkHub
import com.metrolist.innertubex.bodyAsJsonObjectLimited
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.response.AccountMenuResponse
import com.metrolist.innertubex.models.response.AccountsListResponse
import com.metrolist.innertubex.models.response.CreatePlaylistResponse
import com.metrolist.innertubex.models.response.GetSearchSuggestionsResponse
import com.metrolist.innertubex.models.response.PlayerResponse
import com.metrolist.innertubex.pages.AlbumItem
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.BrowseLink
import com.metrolist.innertubex.pages.EpisodeItem
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.PodcastItem
import com.metrolist.innertubex.pages.SongItem as ItxSongItem
import com.metrolist.innertubex.pages.albumPage
import com.metrolist.innertubex.pages.artistPage
import com.metrolist.innertubex.pages.browsePage
import com.metrolist.innertubex.pages.charts
import com.metrolist.innertubex.pages.continuationFlow
import com.metrolist.innertubex.pages.lyricsForVideo
import com.metrolist.innertubex.pages.moodsAndGenres
import com.metrolist.innertubex.pages.moreItems
import com.metrolist.innertubex.pages.moreSearchResults
import com.metrolist.innertubex.pages.moreSections
import com.metrolist.innertubex.pages.playlistPage
import com.metrolist.innertubex.pages.searchPage
import com.metrolist.innertubex.pages.syncedLyricsForVideo
import com.metrolist.innertubex.pages.watchQueue
import io.ktor.client.call.body
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

/**
 * High-level YouTube Music API facade backed exclusively by [InnerTubeBase] (`innertubex`).
 * Preserves SpatialFlow's app-facing [InnerTubeModels] and stream caching contract.
 */
object YouTubeMusic {

    private const val TAG = "YouTubeMusic"

    private val streamUrlCache = LruCache<String, Pair<String, Long>>(256)
    private val activeStreamRequests = ConcurrentHashMap<String, Deferred<Result<String>>>()
    private val activeStreamWaiters = ConcurrentHashMap<String, AtomicInteger>()
    private val resolvedFormatTags = LruCache<String, String>(256)
    private val resolvedProviders = LruCache<String, String>(256)
    private val lastStreamErrors = LruCache<String, Pair<Int?, String>>(128)
    private val trackingUrlCache = LruCache<String, Pair<String?, String?>>(64)
    private const val CACHE_TTL = 6 * 60 * 60 * 1000L

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val innerTube get() = InnerTubeBase.innerTube

    fun clearCache() {
        streamUrlCache.evictAll()
        resolvedFormatTags.evictAll()
        resolvedProviders.evictAll()
        lastStreamErrors.evictAll()
    }

    fun clearVideoCache(videoId: String) {
        streamUrlCache.remove(videoId)
        streamUrlCache.snapshot().keys.forEach { if (it.startsWith("$videoId:")) streamUrlCache.remove(it) }
        activeStreamRequests.entries.removeIf { (k, deferred) ->
            val matches = k == videoId || k.startsWith("$videoId:")
            if (matches) {
                activeStreamWaiters.remove(k)
                deferred.cancel()
            }
            matches
        }
        resolvedFormatTags.remove(videoId)
        resolvedProviders.remove(videoId)
        lastStreamErrors.remove(videoId)
        InnerTubeXResolver.invalidateVideo(videoId)
    }

    fun invalidateStreamCache(videoId: String) {
        clearVideoCache(videoId)
    }

    fun getLastStreamError(videoId: String): Pair<Int?, String>? = lastStreamErrors.get(videoId)

    fun getResolvedFormatTag(videoId: String): String? = resolvedFormatTags.get(videoId)

    fun setResolvedFormatTag(videoId: String, tag: String) {
        resolvedFormatTags.put(videoId, tag)
    }

    fun getResolvedProvider(videoId: String): String? = resolvedProviders.get(videoId)

    fun setResolvedProvider(videoId: String, provider: String) {
        resolvedProviders.put(videoId, provider)
    }

    private fun sanitizeStreamUrl(rawUrl: String): String {
        if (!rawUrl.contains("range=") && !rawUrl.contains("rn=")) return rawUrl
        return rawUrl
            .replace(Regex("&range=[^&]*"), "")
            .replace(Regex("\\?range=[^&]*&"), "?")
            .replace(Regex("\\?range=[^&]*$"), "")
            .replace(Regex("&rn=[^&]*"), "")
            .replace(Regex("\\?rn=[^&]*&"), "?")
            .replace(Regex("\\?rn=[^&]*$"), "")
    }

    private fun getValidCachedStream(key: String): String? {
        val entry = streamUrlCache.get(key) ?: return null
        if (entry.second <= System.currentTimeMillis() || NetworkHub.isStreamUrlExpiring(entry.first)) {
            streamUrlCache.remove(key)
            return null
        }
        return entry.first
    }

    @JvmStatic
    fun prefetch(videoId: String?) {
        if (videoId.isNullOrEmpty()) return
        appScope.launch {
            try {
                getStreamUrl(videoId)
            } catch (_: Exception) {
            }
        }
    }

    // ========== Search ==========

    suspend fun search(query: String, filter: SearchFilter? = null): Result<SearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(12000L.milliseconds) {
                val page = InnerTubeBase.withAnonymousFallbackOnAuthError {
                    innerTube.searchPage(query, InnerTubePageMapper.toItxSearchFilter(filter))
                }
                withContext(Dispatchers.Default) {
                    InnerTubePageMapper.toSearchResult(page)
                }
            }
        }
    }

    suspend fun searchContinuation(continuation: String): Result<SearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(12000L.milliseconds) {
                val page = InnerTubeBase.withAnonymousFallbackOnAuthError {
                    innerTube.moreSearchResults(InnerTubePageMapper.resolveContinuation(continuation))
                }
                withContext(Dispatchers.Default) {
                    SearchResult(
                        items = page.items.map(InnerTubePageMapper::toSearchItem),
                        continuation = InnerTubePageMapper.rememberContinuation(page.continuation),
                    )
                }
            }
        }
    }

    suspend fun searchSuggestions(query: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(2500L.milliseconds) {
                val response = innerTube.getSearchSuggestions(YouTubeClient.WEB_REMIX, query)
                val body = response.body<GetSearchSuggestionsResponse>()
                val suggestions = mutableListOf<String>()
                body.contents.orEmpty().forEach { section ->
                    val sectionContents = section["searchSuggestionsSectionRenderer"]
                        ?.jsonObject?.get("contents")?.jsonArray
                    sectionContents?.forEach { item ->
                        val runs = item.jsonObject["searchSuggestionRenderer"]
                            ?.jsonObject?.get("suggestion")
                            ?.jsonObject?.get("runs")?.jsonArray
                        val text = runs?.joinToString("") {
                            it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
                        }?.takeIf { it.isNotBlank() }
                        if (text != null) suggestions.add(text)
                    }
                }
                suggestions
            }
        }
    }

    // ========== Player & Streaming ==========

    fun getCachedTrackingUrls(videoId: String): Pair<String?, String?>? = trackingUrlCache.get(videoId)

    fun cacheTrackingUrls(videoId: String, playbackUrl: String?, watchtimeUrl: String?) {
        if (videoId.isNotBlank() && (playbackUrl != null || watchtimeUrl != null)) {
            trackingUrlCache.put(videoId, playbackUrl to watchtimeUrl)
        }
    }

    suspend fun player(videoId: String?): Result<PlayerResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (videoId.isNullOrEmpty()) throw IllegalArgumentException("Invalid videoId")

            coroutineScope {
                val streamDeferred = async(Dispatchers.IO) {
                    runCatching { InnerTubeXResolver.extractAudio(videoId) }.getOrNull()
                }
                val playerDeferred = async(Dispatchers.IO) {
                    runCatching {
                        innerTube.player(YouTubeClient.WEB_REMIX, videoId).body<PlayerResponse>()
                    }.getOrNull()
                }

                val extracted = streamDeferred.await()
                val playerResp = playerDeferred.await()
                val pbUrl = playerResp?.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                val wtUrl = playerResp?.playbackTracking?.videostatsWatchtimeUrl?.baseUrl
                if (pbUrl != null || wtUrl != null) {
                    cacheTrackingUrls(videoId, pbUrl, wtUrl)
                }

                val details = playerResp?.videoDetails
                val thumb = details?.thumbnail?.thumbnails?.lastOrNull()?.url
                val durationMs = (details?.lengthSeconds?.toLongOrNull() ?: 0L) * 1000L
                val streams = if (extracted != null && extracted.url.isNotBlank()) {
                    listOf(
                        StreamData(
                            url = sanitizeStreamUrl(extracted.url),
                            mimeType = extracted.mimeType,
                            bitrate = extracted.kbps * 1000,
                            contentLength = null,
                            audioQuality = null,
                        )
                    )
                } else {
                    emptyList()
                }

                PlayerResult(
                    videoId = videoId,
                    title = details?.title ?: "Unknown",
                    artist = details?.author ?: "Unknown Artist",
                    thumbnailUrl = thumb,
                    durationMs = durationMs,
                    streams = streams,
                    playbackUrl = pbUrl,
                    watchtimeUrl = wtUrl,
                )
            }
        }
    }

    suspend fun getStreamUrl(
        videoId: String?,
        forceHighQuality: Boolean = false,
        title: String? = null,
        artist: String? = null,
        isrc: String? = null,
        overridePreferOpus: Boolean? = null,
        isRetry: Boolean = false,
        durationMs: Long? = null,
    ): Result<String> = coroutineScope {
        if (videoId.isNullOrEmpty()) return@coroutineScope Result.failure(IllegalArgumentException("Video ID null"))

        val (audioQuality, dataSaver, forceOpus) = InnerTubeBase.getStreamPreferencesSnapshot()
        val isDataSaver = dataSaver || audioQuality.equals("Data Saver", ignoreCase = true) || audioQuality.equals("Low", ignoreCase = true)
        val preferOpus = overridePreferOpus ?: (!isDataSaver && (forceHighQuality || forceOpus))
        val cacheKey = "$videoId:$audioQuality:${if (preferOpus) "opus" else "aac"}${if (isRetry) ":retry" else ""}"

        if (!forceHighQuality && !isRetry) {
            val cachedUrl = getValidCachedStream(cacheKey)
                ?: (if (overridePreferOpus == null) getValidCachedStream(videoId) else null)
            if (cachedUrl != null) {
                val tag = resolvedFormatTags.get(videoId) ?: "Cached"
                com.codetrio.spatialflow.util.ConsoleLogger.stream("Stream Cache HIT for $videoId -> $tag")
                return@coroutineScope Result.success(cachedUrl)
            }
        }

        val waiters = activeStreamWaiters.computeIfAbsent(cacheKey) { AtomicInteger(0) }
        waiters.incrementAndGet()
        val activeTask = activeStreamRequests.computeIfAbsent(cacheKey) { _ ->
            appScope.async {
                try {
                    var bestUrl: String? = null
                    var formatTag: String? = null

                    var resolvedTitle = title?.takeIf { it.isNotBlank() }
                    var resolvedArtist = artist?.takeIf { it.isNotBlank() }
                    var resolvedDurationSeconds: Long? = durationMs?.takeIf { it > 0 }?.let { it / 1000L }

                    if (resolvedTitle == null && videoId.isNotBlank()) {
                        kotlinx.coroutines.withTimeoutOrNull(2500L) {
                            runCatching {
                                val details = innerTube.player(YouTubeClient.WEB_REMIX, videoId).body<PlayerResponse>().videoDetails
                                if (details != null) {
                                    resolvedTitle = details.title
                                    resolvedArtist = details.author
                                    if (resolvedDurationSeconds == null) {
                                        resolvedDurationSeconds = details.lengthSeconds?.toLongOrNull()
                                    }
                                }
                            }
                        }
                    }

                    val resStartMs = System.currentTimeMillis()
                    lastStreamErrors.remove(videoId)
                    com.codetrio.spatialflow.util.ConsoleLogger.stream("Resolving stream for $videoId (title=\"${resolvedTitle ?: "unknown"}\", isRetry=$isRetry)...")
                    Log.i(TAG, "[PLAYBACK_STEP] YouTubeMusic.getStreamUrl start videoId=$videoId preferOpus=$preferOpus forceHQ=$forceHighQuality isRetry=$isRetry")

                    val ctx = InnerTubeBase.getAppContext()
                        ?: runCatching { com.codetrio.spatialflow.SpatialFlowApplication.instance }.getOrNull()
                    if (!isRetry && !isDataSaver &&
                        !com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager.hasAccounts() &&
                        com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager.canAttemptRefresh()
                    ) {
                        kotlinx.coroutines.withTimeoutOrNull(1500L) {
                            runCatching {
                                com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager.refreshIfNeeded(ctx)
                            }
                        }
                    }
                    val isPoolHealthy = com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.isLosslessPoolHealthy(ctx)
                    val losslessEnabled = !isRetry && !isDataSaver && isPoolHealthy && (ctx == null || com.codetrio.spatialflow.util.QualityModeSelector.isLosslessStreamingEnabled(ctx))

                    if (losslessEnabled && (!resolvedTitle.isNullOrBlank() || videoId.isNotBlank())) {
                        val losslessStartMs = System.currentTimeMillis()
                        try {
                            val preferHiRes = audioQuality.equals("High", ignoreCase = true) ||
                                audioQuality.equals("Highest", ignoreCase = true) ||
                                audioQuality.equals("Hi-Res", ignoreCase = true) ||
                                (ctx != null && com.codetrio.spatialflow.util.QualityModeSelector.isBitPerfectActive(ctx)) ||
                                (com.codetrio.spatialflow.service.dac.UsbDacManager.isDacConnected.value)
                            val pipeline = if (ctx != null) com.codetrio.spatialflow.util.QualityModeSelector.getActiveLosslessPriorityPipeline(ctx)
                            else com.codetrio.spatialflow.data.sourcepool.LosslessProvider.DEFAULT_PRIORITY_ORDER
                            val quotaExceeded = ctx != null && com.codetrio.spatialflow.util.QualityModeSelector.isDailyLosslessQuotaExceeded(ctx)
                            val losslessResult = com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver.resolveStream(
                                videoId = videoId,
                                title = resolvedTitle,
                                artist = resolvedArtist,
                                durationSeconds = resolvedDurationSeconds,
                                preferHiRes = preferHiRes,
                                pipeline = pipeline,
                                context = ctx,
                                skipCommunityPool = quotaExceeded,
                            )
                            if (losslessResult != null && losslessResult.url.isNotBlank()) {
                                bestUrl = losslessResult.url
                                formatTag = losslessResult.formatTag
                                if (losslessResult.isCommunityPool && ctx != null) {
                                    com.codetrio.spatialflow.util.QualityModeSelector.recordLosslessStreamConsumed(ctx)
                                }
                                val cleanProvider = when {
                                    losslessResult.providerName.contains("Tidal Direct") -> "Tidal Direct (Authenticated Account • Hi-Fi FLAC)"
                                    losslessResult.providerName.contains("Tidal Community Pool") -> "Source Pool (Tidal Account • Lossless FLAC)"
                                    losslessResult.providerName.contains("Tidal (Lossy AAC)") -> "Tidal (320 kbps AAC • Direct CDN)"
                                    losslessResult.providerName.contains("Qobuz Hi-Res") -> "Source Pool (Qobuz Hi-Res FLAC • Akamai CDN)"
                                    losslessResult.providerName.contains("Qobuz") -> "Source Pool (Qobuz Studio FLAC • Akamai CDN)"
                                    losslessResult.providerName.contains("Deezer") -> "Deezer Hi-Fi (Lossless FLAC • Direct CDN)"
                                    losslessResult.providerName.contains("Muzo Data") -> "Muzo Data (24-bit Studio FLAC • Edge CDN)"
                                    losslessResult.providerName.contains("Muzo") || losslessResult.providerName.contains("MLS") -> "Muzo Lossless (Studio FLAC • High Fidelity)"
                                    losslessResult.providerName.contains("JioSaavn") -> "JioSaavn Hi-Fi (320 kbps AAC • Direct CDN)"
                                    losslessResult.providerName.startsWith("Addon:") -> "${losslessResult.providerName.removePrefix("Addon:").trim()} (Lossless Addon)"
                                    else -> losslessResult.providerName
                                }
                                resolvedProviders.put(videoId, cleanProvider)
                                com.codetrio.spatialflow.util.ConsoleLogger.stream("✨ $cleanProvider active for $videoId: \"${resolvedTitle ?: videoId}\" [$formatTag]")
                            }
                        } catch (e: Throwable) {
                            if (e is CancellationException) throw e
                            Log.w(TAG, "[PLAYBACK_STEP] Lossless error for $videoId (${System.currentTimeMillis() - losslessStartMs}ms): ${e.message}")
                        }
                    }

                    // Pure InnerTubeX extraction (QuackJS 0.1.4 + PoToken + IOS_PRODUCER + resolve_url fallback)
                    var itxErr: String? = null
                    if (bestUrl.isNullOrEmpty()) {
                        val itxStartMs = System.currentTimeMillis()
                        try {
                            val itxStream = InnerTubeXResolver.extractAudio(
                                videoId = videoId,
                                preferOpus = preferOpus,
                                isDataSaver = isDataSaver,
                            )
                            if (itxStream != null && itxStream.url.isNotBlank()) {
                                bestUrl = itxStream.url
                                val kbpsLabel = if (itxStream.kbps > 0) "${itxStream.kbps} kbps"
                                else if (itxStream.mimeType.contains("opus", ignoreCase = true) || itxStream.mimeType.contains("webm", ignoreCase = true)) "160 kbps" else "128 kbps"
                                val codecLabel = if (itxStream.mimeType.contains("opus", ignoreCase = true) || itxStream.mimeType.contains("webm", ignoreCase = true)) "OPUS" else "AAC"
                                formatTag = "$codecLabel • $kbpsLabel (${itxStream.clientName.ifBlank { "ITX" }})"
                                resolvedProviders.put(videoId, "YouTube Music (InnerTubeX • ${itxStream.profileId})")
                                Log.i(TAG, "[PLAYBACK_STEP] InnerTubeX OK for $videoId [$formatTag] profile=${itxStream.profileId} in ${System.currentTimeMillis() - itxStartMs}ms")
                                com.codetrio.spatialflow.util.ConsoleLogger.stream("⚡ Stream resolved via InnerTubeX (${itxStream.profileId}) for $videoId [$formatTag]")
                            } else {
                                itxErr = "InnerTubeX returned null"
                            }
                        } catch (e: Throwable) {
                            if (e is CancellationException) throw e
                            itxErr = e.message ?: e::class.simpleName
                            Log.w(TAG, "[PLAYBACK_STEP] InnerTubeX failed for $videoId (${System.currentTimeMillis() - itxStartMs}ms): $itxErr")
                        }
                    }

                    if (!bestUrl.isNullOrEmpty()) {
                        val finalUrl = sanitizeStreamUrl(bestUrl)
                        if (!formatTag.isNullOrEmpty()) {
                            resolvedFormatTags.put(videoId, formatTag)
                        }
                        if (!forceHighQuality) {
                            val expiresAt = NetworkHub.extractStreamExpiryMs(finalUrl, CACHE_TTL)
                            streamUrlCache.put(cacheKey, finalUrl to expiresAt)
                            if (preferOpus) {
                                streamUrlCache.put(videoId, finalUrl to expiresAt)
                            }
                        }
                        com.codetrio.spatialflow.util.ConsoleLogger.stream("Playback Ready: $videoId -> $formatTag")
                        Result.success(finalUrl)
                    } else {
                        val summary = itxErr?.let { "ITX: $it" } ?: "No playable stream found"
                        lastStreamErrors.put(videoId, null to summary)
                        Log.e(TAG, "[PLAYBACK_STEP] YouTubeMusic.getStreamUrl FAILED videoId=$videoId elapsed=${System.currentTimeMillis() - resStartMs}ms err=$summary")
                        Result.failure(IllegalStateException(summary))
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    lastStreamErrors.put(videoId, null to (e.message ?: e::class.simpleName.orEmpty()))
                    Result.failure(if (e is Exception) e else RuntimeException(e))
                } finally {
                    activeStreamRequests.remove(cacheKey)
                    activeStreamWaiters.remove(cacheKey)
                }
            }
        }

        var cancelled = false
        return@coroutineScope try {
            activeTask.await()
        } catch (ce: CancellationException) {
            cancelled = true
            throw ce
        } finally {
            if (waiters.decrementAndGet() <= 0) {
                activeStreamWaiters.remove(cacheKey, waiters)
                if (cancelled) {
                    activeStreamRequests.remove(cacheKey, activeTask)
                    activeTask.cancel()
                }
            }
        }
    }

    suspend fun getLoudnessDb(videoId: String): Result<Float> = withContext(Dispatchers.IO) {
        runCatching {
            val player = innerTube.player(YouTubeClient.WEB_REMIX, videoId).body<PlayerResponse>()
            player.playerConfig?.audioConfig?.loudnessDb?.toFloat()
                ?: throw IllegalStateException("Loudness DB not found in player response for $videoId")
        }
    }

    // ========== Home, Explore, Moods & Charts ==========

    suspend fun home(): Result<HomePage> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(15000L.milliseconds) {
                val page = InnerTubeBase.withAnonymousFallbackOnAuthError {
                    innerTube.browsePage("FEmusic_home")
                }
                withContext(Dispatchers.Default) { InnerTubePageMapper.toHomePage(page) }
            }
        }
    }

    suspend fun homeContinuation(continuation: String): Result<HomePage> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(15000L.milliseconds) {
                val page = InnerTubeBase.withAnonymousFallbackOnAuthError {
                    innerTube.moreSections(InnerTubePageMapper.resolveContinuation(continuation))
                }
                withContext(Dispatchers.Default) { InnerTubePageMapper.toHomePage(page) }
            }
        }
    }

    suspend fun explore(): Result<HomePage> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(15000L.milliseconds) {
                val page = InnerTubeBase.withAnonymousFallbackOnAuthError {
                    runCatching { innerTube.browsePage("FEmusic_explore") }
                        .getOrElse { innerTube.charts() }
                }
                withContext(Dispatchers.Default) { InnerTubePageMapper.toHomePage(page) }
            }
        }
    }

    suspend fun moodsAndGenres(): Result<List<HomeSection>> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(15000L.milliseconds) {
                val page = innerTube.moodsAndGenres()
                withContext(Dispatchers.Default) {
                    page.sections.map(InnerTubePageMapper::toHomeSection)
                }
            }
        }
    }

    suspend fun moodCategory(browseId: String, params: String?): Result<HomePage> = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(15000L.milliseconds) {
                val page = innerTube.browsePage(browseId = browseId, params = params)
                withContext(Dispatchers.Default) { InnerTubePageMapper.toHomePage(page) }
            }
        }
    }

    // ========== Albums & Artists ==========

    suspend fun album(browseId: String): Result<AlbumPage> = withContext(Dispatchers.IO) {
        runCatching {
            val page = innerTube.albumPage(browseId)
                ?: throw IllegalStateException("Failed to load album $browseId")
            withContext(Dispatchers.Default) { InnerTubePageMapper.toAlbumPage(page) }
        }
    }

    suspend fun artist(browseId: String): Result<ArtistPage> = withContext(Dispatchers.IO) {
        runCatching {
            val page = innerTube.artistPage(browseId)
                ?: throw IllegalStateException("Failed to load artist $browseId")
            withContext(Dispatchers.Default) { InnerTubePageMapper.toArtistPage(page) }
        }
    }

    // ========== Playlists ==========

    suspend fun playlist(playlistId: String, forceRefresh: Boolean = false): Result<PlaylistPage> = withContext(Dispatchers.IO) {
        runCatching {
            val setLogin = !InnerTubeBase.cookie.isNullOrBlank()
            val page = innerTube.playlistPage(playlistId, setLogin = setLogin)
                ?: throw IllegalStateException("Failed to load playlist $playlistId")
            withContext(Dispatchers.Default) { InnerTubePageMapper.toPlaylistPage(page) }
        }
    }

    suspend fun playlistContinuation(continuation: String): Result<Pair<List<OnlineSong>, String?>> = withContext(Dispatchers.IO) {
        runCatching {
            val setLogin = !InnerTubeBase.cookie.isNullOrBlank()
            val page = innerTube.moreItems(InnerTubePageMapper.resolveContinuation(continuation), setLogin = setLogin)
            val songs = page.items.mapNotNull { item ->
                when (item) {
                    is ItxSongItem -> InnerTubePageMapper.toOnlineSong(item)
                    is EpisodeItem -> InnerTubePageMapper.toOnlineSong(item)
                    else -> null
                }
            }
            songs to InnerTubePageMapper.rememberContinuation(page.continuation)
        }
    }

    suspend fun PlaylistPage.completed(): PlaylistPage {
        var page = this
        var cont = page.continuation
        val allSongs = page.songs.toMutableList()
        var count = 0
        while (!cont.isNullOrBlank() && count < 250) {
            count++
            val res = playlistContinuation(cont).getOrNull() ?: break
            val (newSongs, nextCont) = res
            if (newSongs.isEmpty()) break
            allSongs.addAll(newSongs)
            if (nextCont == cont) break
            cont = nextCont
        }
        return page.copy(songs = allSongs, continuation = null)
    }

    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.removePlaylistSong(YouTubeClient.WEB_REMIX, playlistId, setVideoId, videoId)
            response.status.isSuccess()
        }
    }

    suspend fun renamePlaylist(playlistId: String, newName: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.renamePlaylist(YouTubeClient.WEB_REMIX, playlistId, newName)
            response.status.isSuccess()
        }
    }

    suspend fun createPlaylist(
        title: String,
        description: String = "",
        privacyStatus: String = "PRIVATE",
        videoIds: List<String> = emptyList(),
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.createPlaylist(YouTubeClient.WEB_REMIX, title)
            val created = response.body<CreatePlaylistResponse>()
            val playlistId = created.playlistId
            if (videoIds.isNotEmpty()) {
                videoIds.forEach { vid ->
                    runCatching { innerTube.addToPlaylist(YouTubeClient.WEB_REMIX, playlistId, vid) }
                }
            }
            playlistId
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.deletePlaylist(YouTubeClient.WEB_REMIX, playlistId)
            response.status.isSuccess()
        }
    }

    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            var allOk = true
            for (vid in videoIds) {
                val resp = innerTube.addToPlaylist(YouTubeClient.WEB_REMIX, playlistId, vid)
                if (!resp.status.isSuccess()) allOk = false
            }
            allOk
        }
    }

    // ========== Lyrics & Radio ==========

    suspend fun lyrics(videoId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val plain = runCatching { innerTube.lyricsForVideo(videoId)?.text }.getOrNull()
            if (!plain.isNullOrBlank()) return@runCatching plain

            val synced = runCatching { innerTube.syncedLyricsForVideo(videoId) }.getOrNull()
            val syncedText = synced?.lines?.joinToString("\n") { it.text }?.takeIf { it.isNotBlank() }
            syncedText ?: throw IllegalStateException("No lyrics available for $videoId")
        }
    }

    suspend fun startRadio(videoId: String? = null, playlistId: String? = null): Result<List<OnlineSong>> = withContext(Dispatchers.IO) {
        runCatching {
            val pid = playlistId ?: videoId?.let { "RDAMVM$it" }
                ?: throw IllegalArgumentException("Must provide videoId or playlistId")
            val queue = innerTube.watchQueue(videoId = videoId, playlistId = pid)
            queue.items.items.map(InnerTubePageMapper::toOnlineSong)
        }
    }

    // ========== Subscriptions ==========

    suspend fun subscribeArtist(channelId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.subscribeChannel(YouTubeClient.WEB_REMIX, channelId)
            if (!response.status.isSuccess()) throw IllegalStateException("Subscribe failed: HTTP ${response.status.value}")
            true
        }
    }

    suspend fun unsubscribeArtist(channelId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.unsubscribeChannel(YouTubeClient.WEB_REMIX, channelId)
            if (!response.status.isSuccess()) throw IllegalStateException("Unsubscribe failed: HTTP ${response.status.value}")
            true
        }
    }

    // ========== Sections, Library & Account ==========

    suspend fun section(browseId: String, params: String?): Result<HomeSection> = withContext(Dispatchers.IO) {
        runCatching {
            val page = innerTube.browsePage(browseId = browseId, params = params)
            val first = page.sections.firstOrNull()
            if (first != null) {
                InnerTubePageMapper.toHomeSection(first)
            } else {
                HomeSection(title = page.title.orEmpty(), items = emptyList())
            }
        }
    }

    suspend fun accountProfile(): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.accountMenu(YouTubeClient.WEB_REMIX)
            val menu = response.body<AccountMenuResponse>()
            val header = menu.actions.firstNotNullOfOrNull { action ->
                val popup = action.openPopupAction?.popup
                popup?.multiPageMenuRenderer?.header?.activeAccountHeaderRenderer
                    ?: popup?.popupContent?.multiPageMenuRenderer?.header?.activeAccountHeaderRenderer
            } ?: throw IllegalStateException("Failed to parse user profile")
            InnerTubePageMapper.toUserProfile(header.toAccountInfo())
        }
    }

    suspend fun accountsList(): Result<List<YouTubeChannelAccount>> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.accountsList(YouTubeClient.WEB_REMIX)
            val list = response.body<AccountsListResponse>().extractAccounts()
                .map(InnerTubePageMapper::toChannelAccount)
            if (list.isEmpty()) {
                val profile = accountProfile().getOrNull()
                if (profile != null) {
                    listOf(
                        YouTubeChannelAccount(
                            name = profile.name,
                            handle = profile.handle,
                            email = profile.email,
                            avatarUrl = profile.avatarUrl,
                            pageId = InnerTubeBase.delegatedSessionId,
                            isSelected = true,
                        )
                    )
                } else {
                    emptyList()
                }
            } else {
                list
            }
        }
    }

    suspend fun libraryPlaylists(): Result<List<OnlinePlaylist>> = withContext(Dispatchers.IO) {
        runCatching {
            val first = innerTube.browsePage("FEmusic_liked_playlists", setLogin = true)
            val items = collectAllItems(first, maxPages = 25, setLogin = true)
            items.mapNotNull { item ->
                when (item) {
                    is PlaylistItem -> InnerTubePageMapper.toOnlinePlaylist(item)
                    is BrowseLink -> InnerTubePageMapper.toOnlinePlaylist(item)
                    else -> null
                }
            }
        }
    }

    suspend fun libraryArtists(): Result<List<OnlineArtist>> = withContext(Dispatchers.IO) {
        runCatching {
            val first = innerTube.browsePage("FEmusic_library_corpus_artists", setLogin = true)
            val items = collectAllItems(first, maxPages = 25, setLogin = true)
            items.filterIsInstance<ArtistItem>().map(InnerTubePageMapper::toOnlineArtist)
        }
    }

    suspend fun libraryAlbums(): Result<List<OnlineAlbum>> = withContext(Dispatchers.IO) {
        runCatching {
            val first = innerTube.browsePage("FEmusic_library_corpus_albums", setLogin = true)
            val items = collectAllItems(first, maxPages = 25, setLogin = true)
            items.filterIsInstance<AlbumItem>().map(InnerTubePageMapper::toOnlineAlbum)
        }
    }

    suspend fun libraryPodcasts(): Result<List<OnlinePlaylist>> = withContext(Dispatchers.IO) {
        runCatching {
            val first = innerTube.browsePage("FEmusic_library_corpus_podcasts", setLogin = true)
            val items = collectAllItems(first, maxPages = 25, setLogin = true)
            items.mapNotNull { item ->
                when (item) {
                    is PodcastItem -> InnerTubePageMapper.toOnlinePlaylist(item)
                    is PlaylistItem -> InnerTubePageMapper.toOnlinePlaylist(item)
                    else -> null
                }
            }
        }
    }

    suspend fun history(): Result<List<OnlineSong>> = withContext(Dispatchers.IO) {
        runCatching {
            val page = innerTube.browsePage("FEmusic_history", setLogin = true)
            page.sections.flatMap { it.items }.mapNotNull { item ->
                when (item) {
                    is ItxSongItem -> InnerTubePageMapper.toOnlineSong(item)
                    is EpisodeItem -> InnerTubePageMapper.toOnlineSong(item)
                    else -> null
                }
            }
        }
    }

    private suspend fun collectAllItems(
        firstPage: com.metrolist.innertubex.pages.BrowsePage,
        maxPages: Int,
        setLogin: Boolean,
    ): List<com.metrolist.innertubex.pages.YTItem> {
        val result = firstPage.sections.flatMap { it.items }.toMutableList()
        val firstCont = firstPage.continuation
            ?: firstPage.sections.firstNotNullOfOrNull { it.continuation }
            ?: return result
        val seen = mutableSetOf<String>()
        var cont: com.metrolist.innertubex.pages.PageContinuation? = firstCont
        var pages = 1
        while (cont != null && seen.add(cont.token) && pages < maxPages) {
            val next = runCatching { innerTube.moreItems(cont, setLogin = setLogin) }.getOrNull() ?: break
            result.addAll(next.items)
            cont = next.continuation
            pages++
        }
        return result
    }

    // ========== Track Resolution & Prefetching ==========

    suspend fun resolveVideoIdForTrack(title: String, artist: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val query = "$title - $artist"
            val searchRes = search(query, SearchFilter.SONGS).getOrThrow()
            val song = searchRes.items.firstNotNullOfOrNull { item ->
                when (item) {
                    is SearchItem.Song -> item.song
                    is SearchItem.TopResult -> item.song
                    else -> null
                }
            }
            song?.videoId ?: throw NoSuchElementException("No matching YouTube track found for '$query'")
        }
    }

    fun prefetchStream(videoId: String?) {
        if (videoId.isNullOrEmpty()) return
        prefetchStreams(listOf(videoId))
    }

    fun prefetchStreams(videoIds: List<String>) {
        val targets = videoIds.filter { it.isNotEmpty() }
        if (targets.isEmpty()) return
        appScope.launch {
            targets.forEach { id ->
                val cached = streamUrlCache.get(id)
                if (cached != null && cached.second > System.currentTimeMillis() && !NetworkHub.isStreamUrlExpiring(cached.first)) return@forEach
                launch { runCatching { getStreamUrl(id) } }
            }
        }
    }

    fun preCacheNextSong(song: com.codetrio.spatialflow.model.SongItem) {
        prefetchStream(song.videoId)
    }

    fun setCookie(cookie: String?) {
        InnerTubeBase.syncSession(
            cookie = cookie,
            pageId = InnerTubeBase.delegatedSessionId,
        )
    }

    enum class LikeStatus {
        LIKE, DISLIKE, INDIFFERENT
    }

    suspend fun updateLikeStatus(videoId: String, status: LikeStatus): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response = when (status) {
                LikeStatus.LIKE -> innerTube.likeVideo(YouTubeClient.WEB_REMIX, videoId)
                LikeStatus.DISLIKE -> innerTube.dislikeVideo(YouTubeClient.WEB_REMIX, videoId)
                LikeStatus.INDIFFERENT -> innerTube.unlikeVideo(YouTubeClient.WEB_REMIX, videoId)
            }
            response.status.isSuccess()
        }
    }

    suspend fun getPlaybackPosition(videoId: String): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val response = innerTube.player(YouTubeClient.WEB_REMIX, videoId)
            val root = response.bodyAsJsonObjectLimited(4 * 1024 * 1024)
            val startSeconds = root["playerConfig"]
                ?.jsonObject?.get("playbackStartConfig")
                ?.jsonObject?.get("startSeconds")
                ?.jsonPrimitive?.longOrNull ?: 0L
            startSeconds * 1000L
        }
    }
}
