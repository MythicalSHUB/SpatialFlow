package com.codetrio.spatialflow.data.sourcepool

import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Immutable
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.data.sourcepool.extensions.SpatialAddonEngine
import com.codetrio.spatialflow.data.sourcepool.extensions.SpatialAddonRepository
import com.codetrio.spatialflow.util.ConsoleLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Result of a resolved lossless or high-fidelity audio stream.
 */
@Immutable
data class LosslessStreamResult(
    val url: String,
    val formatTag: String,
    val trackId: String,
    val bitDepth: Int = 16,
    val sampleRateHz: Int = 44100,
    val providerName: String = "Lossless",
    val isCommunityPool: Boolean = false
)

/**
 * Multi-source resolver that acquires direct FLAC / Hi-Fi audio streams
 * across Muzo Data API, Monochrome, Qobuz Source Pool, Tidal, Deezer, and JioSaavn.
 *
 * Includes in-memory caching, metadata sanitization, duration validation,
 * and strict timeout boundaries to guarantee zero playback stalling.
 */
object LosslessStreamResolver {

    private const val TAG = "LosslessStreamResolver"
    private const val RESOLVER_TIMEOUT_MS = 3500L
    private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L // 6 hours

    private val communityGatewayBase: String
        get() = com.codetrio.spatialflow.BuildConfig.COMMUNITY_GATEWAY_URL.trim().trimEnd('/')

    private fun isGatewayActive(): Boolean {
        return communityGatewayBase.isNotBlank() && SourcePoolClient.isGatewayAvailable()
    }

    private fun sanitizeUrl(url: String): String {
        return try {
            val uri = java.net.URI(url)
            val host = uri.host ?: "cdn"
            "https://$host/[REDACTED]"
        } catch (_: Exception) {
            "[PROTECTED_STREAM]"
        }
    }

    private val httpClient: OkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private data class CachedEntry(
        val result: LosslessStreamResult,
        val expiresAt: Long
    )

    private val cache = LruCache<String, CachedEntry>(128)
    private val failedUrls = ConcurrentHashMap.newKeySet<String>()
    private val tidalTokenCooldowns = ConcurrentHashMap<String, Long>()
    private val hostThrottleTracker = HostThrottleTracker()

    internal class HostThrottleTracker(
        private val clockMs: () -> Long = System::currentTimeMillis
    ) {
        companion object {
            const val DEFAULT_COOLDOWN_MS = 15 * 60 * 1000L

            fun extractHost(url: String): String = try {
                java.net.URI(url).host?.lowercase(Locale.ROOT).orEmpty()
            } catch (_: Exception) {
                ""
            }

            fun isDeprioritizedHost(url: String): Boolean {
                val host = extractHost(url)
                return host.contains("calm-bread") || url.contains("calm-bread", ignoreCase = true)
            }
        }

        private val cooldowns = ConcurrentHashMap<String, Long>()

        fun markThrottled(hostOrUrl: String, cooldownMs: Long = DEFAULT_COOLDOWN_MS) {
            val raw = hostOrUrl.trim().lowercase(Locale.ROOT)
            if (raw.isBlank()) return
            val host = if (raw.contains("://")) extractHost(raw) else raw
            if (host.isBlank()) return
            cooldowns[host] = clockMs() + cooldownMs
        }

        fun isThrottled(urlOrHost: String): Boolean {
            val raw = urlOrHost.trim().lowercase(Locale.ROOT)
            if (raw.isBlank()) return false
            val host = if (raw.contains("://")) extractHost(raw) else raw
            if (host.isBlank()) return false
            val until = cooldowns[host] ?: return false
            return if (clockMs() < until) {
                true
            } else {
                cooldowns.remove(host)
                false
            }
        }

        fun rankScore(url: String): Int = when {
            isThrottled(url) -> 2
            isDeprioritizedHost(url) -> 1
            else -> 0
        }

        fun sortCandidates(urls: List<String>): List<String> = urls.sortedBy { rankScore(it) }

        fun clear() = cooldowns.clear()
    }

    fun markHostThrottled(host: String, cooldownMs: Long = HostThrottleTracker.DEFAULT_COOLDOWN_MS) {
        if (host.isNotBlank()) {
            hostThrottleTracker.markThrottled(host, cooldownMs)
            Log.w(TAG, "Stream host placed in ${cooldownMs / 1000}s throttle cooldown: $host")
            ConsoleLogger.stream("⚠️ Host throttled ($host), cooling down for ${cooldownMs / 60_000} min")
        }
    }

    fun isHostThrottled(url: String): Boolean = hostThrottleTracker.isThrottled(url)

    fun rankHostScore(url: String): Int = hostThrottleTracker.rankScore(url)

    fun sortCandidatesByHostHealth(urls: List<String>): List<String> = hostThrottleTracker.sortCandidates(urls)

    fun markTidalToken429(token: String) {
        if (token.isNotBlank()) {
            val cooldownUntil = System.currentTimeMillis() + 15 * 60 * 1000L // 15-minute cooldown
            tidalTokenCooldowns[token] = cooldownUntil
            Log.w(TAG, "Tidal token placed in 429 cooldown until $cooldownUntil: ${token.take(12)}...")
            ConsoleLogger.stream("⚠️ Tidal Pool account rate-limited (HTTP 429), cooling down for 15 min")
        }
    }

    fun isTidalTokenInCooldown(token: String): Boolean {
        val cooldownUntil = tidalTokenCooldowns[token] ?: return false
        return if (System.currentTimeMillis() < cooldownUntil) {
            true
        } else {
            tidalTokenCooldowns.remove(token)
            false
        }
    }

    /**
     * Rapid health check indicating whether any lossless pool resources are currently operable.
     * Prevents delaying standard YouTube/InnerTube playback by 3.5s when all pool accounts are 429'd or offline.
     */
    fun isLosslessPoolHealthy(context: android.content.Context?): Boolean {
        // Muzo Data API operates under user-provided developer keys independent of leased accounts
        if (com.codetrio.spatialflow.data.muzo.MuzoAccountManager.hasKey()) return true

        // Monochrome is a direct lossless resolver independent of leased accounts
        if (MonochromeStreamProvider.isConfigured(context)) return true

        val hasDeezerPersonal = context?.let { com.codetrio.spatialflow.util.QualityModeSelector.getDeezerArl(it)?.isNotBlank() } ?: false
        val hasTidalPersonal = context?.let { com.codetrio.spatialflow.util.QualityModeSelector.getTidalAccessToken(it)?.isNotBlank() } ?: false
        if (hasDeezerPersonal || hasTidalPersonal) return true

        if (SourcePoolAccountManager.isInFailureBackoff() && !SourcePoolAccountManager.hasAccounts()) {
            return false
        }

        val tidalAccounts = SourcePoolAccountManager.getTidalAccounts()
        val allTidalInCooldown = tidalAccounts.isNotEmpty() && tidalAccounts.all { isTidalTokenInCooldown(it.token) }
        val qobuzTokens = SourcePoolAccountManager.getQobuzTokens()
        val deezerArls = SourcePoolAccountManager.getDeezerArls()

        if ((tidalAccounts.isNotEmpty() && !allTidalInCooldown) || qobuzTokens.isNotEmpty() || deezerArls.isNotEmpty()) {
            return true
        }
        return SourcePoolAccountManager.canAttemptRefresh() && !SourcePoolAccountManager.isInFailureBackoff()
    }

    fun markUrlFailed(url: String) {
        if (url.isNotBlank()) {
            if (failedUrls.size > 256) failedUrls.clear()
            failedUrls.add(url)
            cache.snapshot().forEach { (k, v) -> if (v.result.url == url) cache.remove(k) }
            Log.w(TAG, "Blacklisted failing stream URL: ${sanitizeUrl(url)}")
        }
    }

    fun isUrlBlacklisted(url: String): Boolean = failedUrls.contains(url)

    fun invalidate(videoId: String) {
        if (videoId.isNotBlank()) {
            cache.snapshot().forEach { (k, v) ->
                if (k.contains(videoId) || v.result.trackId == videoId) cache.remove(k)
            }
        }
    }

    fun invalidateAll() {
        cache.evictAll()
        failedUrls.clear()
        hostThrottleTracker.clear()
    }

    /**
     * Speculatively resolves and caches the lossless stream for the upcoming track in the queue,
     * ensuring zero-latency gapless playback handoff.
     */
    fun preloadNextTrack(
        videoId: String?,
        title: String?,
        artist: String?,
        durationSeconds: Long? = null,
        preferHiRes: Boolean = false,
        pipeline: List<LosslessProvider>? = null,
        context: android.content.Context? = null
    ) {
        val cleanVideoId = videoId?.trim().orEmpty()
        val cleanTitle = title?.trim().orEmpty()
        if (cleanVideoId.isBlank() && cleanTitle.isBlank()) return

        CoroutineScope(Dispatchers.IO).launch {
            try {
                resolveStream(
                    videoId = cleanVideoId,
                    title = cleanTitle,
                    artist = artist,
                    durationSeconds = durationSeconds,
                    preferHiRes = preferHiRes,
                    pipeline = pipeline,
                    context = context
                )
            } catch (_: Throwable) {
                // Preload exceptions ignored so normal playback is unaffected
            }
        }
    }

    private enum class ProbeResult { LIVE, DEAD, TIMEOUT }
    private data class ProbeOutcome(val status: ProbeResult, val ttfbMs: Long = 0L)

    /**
     * Fast range probe (bytes=0-100) verifying the audio URL is alive and does not return HTTP 404, 403, 5xx or HTML error pages.
     * Distinguishes definitive DEAD responses from transient TIMEOUTs and measures response TTFB for mirror selection.
     */
    private fun probeStreamUrlLiveWithTiming(url: String): ProbeOutcome {
        if (failedUrls.contains(url)) return ProbeOutcome(ProbeResult.DEAD)
        if (url.contains("range=")) {
            Log.w(TAG, "Liveness probe rejected preview range stream URL: ${sanitizeUrl(url)}")
            return ProbeOutcome(ProbeResult.DEAD)
        }
        // Fast-path: Custom pseudo-schemes handled by internal data sources
        if (url.startsWith("deezer://") || url.startsWith("tidal-dash://")) {
            return ProbeOutcome(ProbeResult.LIVE, 0L)
        }
        val t0 = System.nanoTime()
        return try {
            val probeClient = httpClient.newBuilder()
                .dns(com.codetrio.spatialflow.data.network.FastFallbackDns)
                .connectTimeout(2000, TimeUnit.MILLISECONDS)
                .readTimeout(2000, TimeUnit.MILLISECONDS)
                .callTimeout(2500, TimeUnit.MILLISECONDS)
                .build()
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
                .header("Range", "bytes=0-100")
                .get()

            val isMuzoHost = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.isMuzoMediaUrl(url)
            if (isMuzoHost) {
                val muzoKey = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.getApiKey()
                if (muzoKey.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $muzoKey")
                    reqBuilder.header("X-API-Key", muzoKey)
                }
            }
            val request = reqBuilder.build()

            probeClient.newCall(request).execute().use { response ->
                val ttfbMs = (System.nanoTime() - t0) / 1_000_000L
                if (response.code in 200..299 || response.code in 300..399) {
                    val contentType = response.header("Content-Type")?.lowercase(Locale.ROOT).orEmpty()
                    if (contentType.contains("text/html") || contentType.contains("application/json") || contentType.contains("text/plain")) {
                        Log.w(TAG, "Liveness probe rejected non-audio Content-Type ($contentType) for ${sanitizeUrl(url)}")
                        return@use ProbeOutcome(ProbeResult.DEAD, ttfbMs)
                    }
                    return@use ProbeOutcome(ProbeResult.LIVE, ttfbMs)
                }
                Log.w(TAG, "Liveness probe failed with HTTP ${response.code} for ${sanitizeUrl(url)}")
                ProbeOutcome(ProbeResult.DEAD, ttfbMs)
            }
        } catch (e: Exception) {
            val ttfbMs = (System.nanoTime() - t0) / 1_000_000L
            Log.w(TAG, "Liveness probe timeout/error for ${sanitizeUrl(url)}: ${e.message}")
            ProbeOutcome(ProbeResult.TIMEOUT, ttfbMs)
        }
    }

    private fun probeStreamUrlLive(url: String): ProbeResult = probeStreamUrlLiveWithTiming(url).status

    private fun verifyStreamUrlLive(url: String): Boolean = probeStreamUrlLive(url) == ProbeResult.LIVE

    /** Non-TIMEOUT liveness check for quality upgrades (rejects definitive HTTP errors/HTML while allowing slow CDNs). */
    fun isUpgradeUrlPlayable(url: String): Boolean = probeStreamUrlLive(url) != ProbeResult.DEAD

    /**
     * Resolves a direct audio stream for the specified track across configured providers in priority order.
     * Evaluates Muzo Data API, Monochrome, Deezer, Tidal, and Qobuz concurrently until a live stream is verified.
     */
    suspend fun resolveStream(
        videoId: String? = null,
        title: String? = null,
        artist: String? = null,
        durationSeconds: Long? = null,
        preferHiRes: Boolean = false,
        pipeline: List<LosslessProvider>? = null,
        provider: LosslessProvider? = null,
        context: android.content.Context? = null,
        skipCommunityPool: Boolean = false
    ): LosslessStreamResult? = withContext(Dispatchers.IO) {
        val rawTitle = title?.trim().orEmpty()
        val rawArtist = artist?.trim().orEmpty()
        val cleanVideoId = videoId?.trim().orEmpty()

        if (cleanVideoId.isBlank() && rawTitle.isBlank()) return@withContext null

        val hasDeezerPersonal = context?.let { com.codetrio.spatialflow.util.QualityModeSelector.getDeezerArl(it)?.isNotBlank() } ?: false
        val hasTidalPersonal = context?.let { com.codetrio.spatialflow.util.QualityModeSelector.getTidalAccessToken(it)?.isNotBlank() } ?: false
        val activeAddons = SpatialAddonRepository.getActiveAddons()
        val hasAddons = activeAddons.isNotEmpty()

        if (skipCommunityPool && !hasDeezerPersonal && !hasTidalPersonal && !hasAddons) {
            ConsoleLogger.stream("Daily lossless quota reached; personal accounts not configured. Seamlessly playing high quality.")
            Log.i(TAG, "Daily lossless quota reached for \"$rawTitle\", falling back to standard stream")
            return@withContext null
        }

        val basePipeline = pipeline
            ?: (if (provider != null) listOf(provider) else LosslessProvider.DEFAULT_PRIORITY_ORDER)

        val orderedPipeline = if (preferHiRes) {
            // Prioritize Hi-Res capable services (Qobuz 24-bit, Tidal Master, Monochrome 24-bit) ahead of 16-bit CD-only services
            basePipeline.sortedByDescending { it == LosslessProvider.QOBUZ || it == LosslessProvider.TIDAL || it == LosslessProvider.MONOCHROME }
        } else {
            basePipeline
        }

        val effectivePipeline = if (skipCommunityPool) {
            orderedPipeline.filter { p ->
                (p == LosslessProvider.DEEZER && hasDeezerPersonal) ||
                (p == LosslessProvider.TIDAL && hasTidalPersonal) ||
                p == LosslessProvider.MONOCHROME ||
                p == LosslessProvider.MUZO
            }
        } else {
            orderedPipeline
        }

        if (effectivePipeline.isEmpty() && !hasAddons) {
            return@withContext null
        }

        val addonKey = if (hasAddons) "addons:" + activeAddons.joinToString(",") { it.id } else ""
        val pipelineKey = (effectivePipeline.map { it.id } + listOf(addonKey)).filter { it.isNotBlank() }.joinToString("-")
        val cacheKey = buildCacheKey(cleanVideoId, rawTitle, rawArtist, preferHiRes, pipelineKey)
        val cached = cache.get(cacheKey)
        if (cached != null && cached.expiresAt > System.currentTimeMillis() && (!skipCommunityPool || !cached.result.isCommunityPool)) {
            ConsoleLogger.stream("⚡ Lossless cache hit [${cached.result.providerName}]: \"$rawTitle\" [${cached.result.formatTag}]")
            Log.d(TAG, "Lossless stream cache hit: $cacheKey")
            return@withContext cached.result
        }

        val targetSources = (activeAddons.map { "Addon: ${it.name}" } + effectivePipeline.map { it.displayName }).joinToString(" ➔ ")
        ConsoleLogger.stream("Searching Lossless streams concurrently across [$targetSources] for: \"$rawTitle\"${if (rawArtist.isNotBlank()) " by \"$rawArtist\"" else ""}")

        // Refresh leased credentials from SourcePool (Tidal, Qobuz, Deezer) non-blockingly if not yet populated
        if (!skipCommunityPool && !SourcePoolAccountManager.hasAccounts() && SourcePoolAccountManager.canAttemptRefresh()) {
            SourcePoolAccountManager.refreshAsync(context)
        }

        val isManual = provider != null || (effectivePipeline.size == 1 && !hasAddons)
        val resolverTimeout = when {
            isManual -> 5000L
            preferHiRes -> 4500L
            else -> RESOLVER_TIMEOUT_MS
        }
        withTimeoutOrNull(resolverTimeout) {
            try {
                coroutineScope {
                    val winner = CompletableDeferred<LosslessStreamResult>()
                    val bestFallbackCandidate = java.util.concurrent.atomic.AtomicReference<LosslessStreamResult?>(null)
                    val jobs = effectivePipeline.map { targetProvider ->
                        launch(Dispatchers.IO) {
                            try {
                                val candidate = when (targetProvider) {
                                    LosslessProvider.MUZO -> {
                                        if (cleanVideoId.isNotBlank()) {
                                            resolveMuzoDataStream(cleanVideoId)
                                        } else null
                                    }
                                    LosslessProvider.MONOCHROME -> {
                                        if (rawTitle.isNotBlank() && MonochromeStreamProvider.isConfigured(context)) {
                                            MonochromeStreamProvider.resolveStream(rawTitle, rawArtist, durationSeconds, preferHiRes, context)
                                        } else null
                                    }
                                    LosslessProvider.QOBUZ -> {
                                        if (rawTitle.isNotBlank() && !skipCommunityPool) {
                                            resolveQobuzStream(rawTitle, rawArtist, durationSeconds, preferHiRes, skipCommunityPool)
                                        } else null
                                    }
                                    LosslessProvider.DEEZER -> {
                                        if (rawTitle.isNotBlank()) {
                                            resolveDeezerStream(rawTitle, rawArtist, durationSeconds, context, skipCommunityPool)
                                        } else null
                                    }
                                    LosslessProvider.TIDAL -> {
                                        if (rawTitle.isNotBlank()) {
                                            resolveTidalStream(rawTitle, rawArtist, durationSeconds, preferHiRes, context, skipCommunityPool)
                                        } else null
                                    }
                                    LosslessProvider.SAAVN -> {
                                        if (rawTitle.isNotBlank() && !skipCommunityPool && JioSaavnStreamProvider.isConfigured()) {
                                            JioSaavnStreamProvider.resolveStream(rawTitle, rawArtist, durationSeconds)
                                        } else null
                                    }
                                    LosslessProvider.YOUTUBE -> null
                                }

                                if (candidate != null) {
                                    val isFlac = candidate.formatTag.contains("FLAC", ignoreCase = true) ||
                                        candidate.providerName.contains("FLAC", ignoreCase = true) ||
                                        candidate.bitDepth > 16 || candidate.sampleRateHz > 44100

                                    when (probeStreamUrlLive(candidate.url)) {
                                        ProbeResult.LIVE -> {
                                            if (isFlac || effectivePipeline.size == 1 || provider != null) {
                                                winner.complete(candidate)
                                            } else {
                                                if (bestFallbackCandidate.compareAndSet(null, candidate)) {
                                                    launch {
                                                        delay(750L)
                                                        if (!winner.isCompleted) {
                                                            winner.complete(candidate)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        ProbeResult.TIMEOUT -> {
                                            // Retain timed-out candidate as fallback without blacklisting
                                            bestFallbackCandidate.compareAndSet(null, candidate)
                                        }
                                        ProbeResult.DEAD -> {
                                            Log.w(TAG, "Lossless candidate URL from ${candidate.providerName} failed liveness check (404/dead): ${sanitizeUrl(candidate.url)}")
                                            markUrlFailed(candidate.url)
                                            ConsoleLogger.stream("⚠️ Lossless link from ${candidate.providerName} dead/404 for: \"$rawTitle\"")
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Provider ${targetProvider.displayName} failed: ${e.message}")
                            }
                        }
                    }

                    val addonJobs = if (rawTitle.isNotBlank()) {
                        activeAddons.map { addon ->
                            launch(Dispatchers.IO) {
                                try {
                                    val addonStream = SpatialAddonEngine.resolveTrack(
                                        addon = addon,
                                        title = rawTitle,
                                        artist = rawArtist,
                                        targetDurationSeconds = durationSeconds
                                    )
                                    if (addonStream != null) {
                                        val candidate = LosslessStreamResult(
                                            url = addonStream.streamUrl,
                                            formatTag = addonStream.formatTag,
                                            trackId = "${addon.id}_match",
                                            bitDepth = addonStream.bitDepth,
                                            sampleRateHz = addonStream.sampleRateHz,
                                            providerName = addon.name,
                                            isCommunityPool = false
                                        )
                                        if (verifyStreamUrlLive(candidate.url)) {
                                            val isFlac = candidate.formatTag.contains("FLAC", ignoreCase = true) ||
                                                candidate.bitDepth > 16 || candidate.sampleRateHz > 44100
                                            if (isFlac || effectivePipeline.isEmpty() || provider != null) {
                                                winner.complete(candidate)
                                            } else {
                                                if (bestFallbackCandidate.compareAndSet(null, candidate)) {
                                                    launch {
                                                        delay(750L)
                                                        if (!winner.isCompleted) {
                                                            winner.complete(candidate)
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            Log.w(TAG, "Lossless candidate URL from ${candidate.providerName} failed liveness check: ${sanitizeUrl(candidate.url)}")
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.w(TAG, "Addon ${addon.name} resolution failed: ${e.message}")
                                }
                            }
                        }
                    } else emptyList()

                    val allJobs = jobs + addonJobs

                    // Complete with winner or best high-fidelity fallback if no FLAC candidate resolved
                    launch {
                        allJobs.joinAll()
                        val fallback = bestFallbackCandidate.get()
                        if (fallback != null) {
                            winner.complete(fallback)
                        } else {
                            winner.completeExceptionally(NoSuchElementException("No provider resolved"))
                        }
                    }

                    val result = try {
                        winner.await()
                    } catch (_: Throwable) {
                        null
                    }

                    // Cancel pending slower jobs immediately once winner found or all failed
                    allJobs.forEach { it.cancel() }

                    if (result != null) {
                        cache.put(cacheKey, CachedEntry(result, System.currentTimeMillis() + CACHE_TTL_MS))
                        ConsoleLogger.stream("🎵 Stream acquired [${result.providerName}]: \"$rawTitle\" [${result.formatTag}]")
                        Log.i(TAG, "Successfully resolved stream via ${result.providerName} for \"$rawTitle\" [${result.formatTag}]")
                        result
                    } else {
                        ConsoleLogger.stream("No lossless match found in pipeline for: \"$rawTitle\" (falling back to YouTube)")
                        null
                    }
                }
            } catch (e: Exception) {
                ConsoleLogger.stream("Stream resolution error: ${e.message ?: "unknown"}")
                Log.w(TAG, "Stream resolution failed for \"$rawTitle\": ${e.message}")
                null
            }
        }
    }

    /**
     * Resolves an authenticated 24-bit Lossless FLAC stream from the official Muzo Data API (https://data.kouzu.in).
     * Bypasses community pool limits as Muzo streams operate under separate server quotas and are 100% unmetered on CDN.
     */
    private suspend fun resolveMuzoDataStream(videoId: String): LosslessStreamResult? {
        val apiKey = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.getApiKey()
        if (apiKey.isBlank()) {
            return null
        }

        val pref = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.streamPref.value
        val streamResponse = when (pref) {
            com.codetrio.spatialflow.data.muzo.MuzoStreamPref.M4A_320K -> {
                com.codetrio.spatialflow.data.muzo.MuzoApiClient.resolveAacStream(videoId, apiKey)
            }
            com.codetrio.spatialflow.data.muzo.MuzoStreamPref.LOSSLESS_FLAC -> {
                com.codetrio.spatialflow.data.muzo.MuzoApiClient.resolveLosslessStream(videoId, apiKey)
            }
            com.codetrio.spatialflow.data.muzo.MuzoStreamPref.AUTO -> {
                // Single combined call returns losslessUrl + m4aUrl + canvasUrl for 1 quota unit
                com.codetrio.spatialflow.data.muzo.MuzoApiClient.resolveCombinedStream(videoId, apiKey)
            }
        }

        if (streamResponse != null) {
            val rawFlacCandidates = (streamResponse.losslessUrls + listOfNotNull(streamResponse.losslessUrl.takeIf { it.isNotBlank() }))
                .distinct().filter { it.isNotBlank() && !isUrlBlacklisted(it) }
            val rawM4aCandidates = (streamResponse.m4aUrls + listOfNotNull(streamResponse.m4aUrl.takeIf { it.isNotBlank() }))
                .distinct().filter { it.isNotBlank() && !isUrlBlacklisted(it) }

            val flacCandidates = sortCandidatesByHostHealth(rawFlacCandidates)
            val m4aCandidates = sortCandidatesByHostHealth(rawM4aCandidates)

            val wantM4aFirst = pref == com.codetrio.spatialflow.data.muzo.MuzoStreamPref.M4A_320K || flacCandidates.isEmpty()

            // In AUTO mode, prefer healthy M4A_320K ahead of deprioritized (calm-bread) or throttled FLAC hosts.
            val orderedAttempts: List<Pair<String, Boolean>> = when {
                wantM4aFirst -> m4aCandidates.map { it to false }
                pref == com.codetrio.spatialflow.data.muzo.MuzoStreamPref.AUTO -> {
                    val healthyFlac = flacCandidates.filter { rankHostScore(it) == 0 }.map { it to true }
                    val healthyM4a = m4aCandidates.filter { rankHostScore(it) == 0 }.map { it to false }
                    val deprioritizedFlac = flacCandidates.filter { rankHostScore(it) == 1 }.map { it to true }
                    val deprioritizedM4a = m4aCandidates.filter { rankHostScore(it) == 1 }.map { it to false }
                    val throttledFlac = flacCandidates.filter { rankHostScore(it) >= 2 }.map { it to true }
                    val throttledM4a = m4aCandidates.filter { rankHostScore(it) >= 2 }.map { it to false }
                    healthyFlac + healthyM4a + deprioritizedFlac + deprioritizedM4a + throttledFlac + throttledM4a
                }
                else -> flacCandidates.map { it to true }
            }

            var bestSlowCandidate: Triple<String, Boolean, Long>? = null
            for ((index, attempt) in orderedAttempts.withIndex()) {
                val (url, isFlac) = attempt
                val outcome = probeStreamUrlLiveWithTiming(url)
                when (outcome.status) {
                    ProbeResult.LIVE -> {
                        val hasFasterTierPeer = index < orderedAttempts.lastIndex &&
                            rankHostScore(orderedAttempts[index + 1].first) <= rankHostScore(url) &&
                            orderedAttempts[index + 1].second == isFlac
                        if (outcome.ttfbMs <= 1200L || !hasFasterTierPeer) {
                            val chosen = if (bestSlowCandidate != null && bestSlowCandidate.third < outcome.ttfbMs && bestSlowCandidate.second == isFlac) {
                                bestSlowCandidate.first to bestSlowCandidate.second
                            } else {
                                url to isFlac
                            }
                            val tag = if (chosen.second) "FLAC • Lossless" else "AAC • 320 kbps (Direct)"
                            ConsoleLogger.stream("⚡ Muzo Data API stream acquired for $videoId via CDN [$tag]")
                            return LosslessStreamResult(
                                url = chosen.first,
                                formatTag = tag,
                                trackId = videoId,
                                bitDepth = 16,
                                sampleRateHz = 44100,
                                providerName = "Muzo Data",
                                isCommunityPool = false
                            )
                        } else if (bestSlowCandidate == null || outcome.ttfbMs < bestSlowCandidate.third) {
                            bestSlowCandidate = Triple(url, isFlac, outcome.ttfbMs)
                        }
                    }
                    ProbeResult.DEAD -> {
                        markUrlFailed(url)
                    }
                    ProbeResult.TIMEOUT -> {
                        // Do not blacklist transient timeouts; continue to next mirror
                    }
                }
            }
            if (bestSlowCandidate != null) {
                val tag = if (bestSlowCandidate.second) "FLAC • Lossless" else "AAC • 320 kbps (Direct)"
                ConsoleLogger.stream("⚡ Muzo Data API stream acquired for $videoId via CDN [$tag] (${bestSlowCandidate.third}ms TTFB)")
                return LosslessStreamResult(
                    url = bestSlowCandidate.first,
                    formatTag = tag,
                    trackId = videoId,
                    bitDepth = 16,
                    sampleRateHz = 44100,
                    providerName = "Muzo Data",
                    isCommunityPool = false
                )
            }
        }
        return null
    }

    private suspend fun resolveQobuzStream(
        rawTitle: String,
        rawArtist: String,
        durationSeconds: Long?,
        preferHiRes: Boolean,
        skipCommunityPool: Boolean = false
    ): LosslessStreamResult? {
        if (skipCommunityPool) return null
        val cleanTitle = cleanTrackTitle(rawTitle)
        val cleanArtist = cleanArtistName(rawArtist)
        val searchQuery = if (cleanArtist.isNotBlank()) "$cleanTitle $cleanArtist" else cleanTitle

        Log.d(TAG, "Resolving Qobuz stream for query: \"$searchQuery\"")

        // Step 1: Search track items (try combined query, fallback to clean title)
        var candidate = searchBestCandidate(searchQuery, cleanTitle, cleanArtist, durationSeconds)
        if (candidate == null && cleanArtist.isNotBlank()) {
            candidate = searchBestCandidate(cleanTitle, cleanTitle, cleanArtist, durationSeconds)
        }
        if (candidate == null) return null
        Log.d(TAG, "Qobuz match: \"${candidate.title}\" by \"${candidate.artist}\" (score=${candidate.score})")

        // Step 2: Download stream URL for matched track ID
        // Quality 27 = FLAC 24-bit up to 192kHz, Quality 7 = FLAC 24-bit up to 96kHz, Quality 6 = FLAC 16-bit 44.1kHz
        // Try direct authenticated tokens from SourcePool first (full FLAC direct stream via Akamai CDN)
        val tokens = SourcePoolAccountManager.getQobuzTokens()
        Log.d(TAG, "Qobuz candidate match: \"${candidate.title}\" (id=${candidate.trackId}) with ${tokens.size} active pool tokens")
        for (token in tokens) {
            val direct = if (preferHiRes) {
                fetchDownloadDirect(token, candidate.trackId, 27)
                    ?: fetchDownloadDirect(token, candidate.trackId, 7)
                    ?: fetchDownloadDirect(token, candidate.trackId, 6)
            } else {
                fetchDownloadDirect(token, candidate.trackId, 6)
                    ?: fetchDownloadDirect(token, candidate.trackId, 7)
                    ?: fetchDownloadDirect(token, candidate.trackId, 27)
            }
            if (direct != null) {
                return direct
            }
        }

        val targetQuality = if (preferHiRes) 7 else 6
        return (if (preferHiRes) fetchDownloadStream(candidate.trackId, 27) else null)
            ?: (if (preferHiRes) fetchDownloadStream(candidate.trackId, 7) else null)
            ?: fetchDownloadStream(candidate.trackId, targetQuality)
    }

    private data class TrackCandidate(
        val trackId: String,
        val title: String,
        val artist: String,
        val durationSeconds: Long?,
        val score: Int
    )

    private fun searchQobuzCatalogDirect(
        query: String,
        cleanTitle: String,
        cleanArtist: String,
        targetDurationSeconds: Long?
    ): TrackCandidate? {
        val tokens = SourcePoolAccountManager.getQobuzTokens()
        if (tokens.isEmpty()) return null
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
        val qobuzBase = BuildConfig.QOBUZ_API_URL.trim().trimEnd('/')
        if (qobuzBase.isBlank()) return null
        for (token in tokens) {
            val url = "$qobuzBase/catalog/search?query=$encodedQuery&limit=10&app_id=${token.appId}"
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
                    .header("X-App-Id", token.appId)
                    .header("X-User-Auth-Token", token.token)
                    .header("Accept", "application/json")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        handleQobuzAuthFailure(token, response.code)
                        return@use
                    }
                    val body = response.body.string()
                    if (body.isBlank()) return@use

                    val tracksArray = extractTracksArray(body) ?: return@use
                    val cand = parseBestCandidateFromTracksArray(tracksArray, cleanTitle, cleanArtist, targetDurationSeconds)
                    if (cand != null) {
                        Log.d(TAG, "Direct Qobuz search found: \"${cand.title}\" (id=${cand.trackId}, score=${cand.score})")
                        return cand
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Direct Qobuz search error with token: ${e.message}")
            }
        }
        return null
    }

    private fun parseBestCandidateFromTracksArray(
        tracksArray: JSONArray,
        cleanTitle: String,
        cleanArtist: String,
        targetDurationSeconds: Long?
    ): TrackCandidate? {
        var bestCandidate: TrackCandidate? = null
        var highestScore = -1

        val normalizedExpectedTitle = normalize(cleanTitle)
        val normalizedExpectedArtist = normalize(cleanArtist)

        for (i in 0 until tracksArray.length()) {
            val rawItem = tracksArray.optJSONObject(i) ?: continue
            val item = rawItem.optJSONObject("content") ?: rawItem
            val trackId = item.optString("id").ifBlank {
                item.optLong("id", 0L).takeIf { it > 0 }?.toString()
            } ?: continue

            val itemTitle = item.optString("title")
            if (itemTitle.isBlank()) continue

            val itemArtist = item.optJSONObject("performer")?.optString("name")
                ?: item.optString("artist")
                ?: item.optJSONObject("album")?.optJSONObject("artist")?.optString("name")
                ?: ""

            val itemDuration = item.optLong("duration", -1L).takeIf { it > 0 }

            val score = scoreMatch(
                candidateTitle = itemTitle,
                candidateArtist = itemArtist,
                candidateDuration = itemDuration,
                expectedTitle = cleanTitle,
                expectedArtist = cleanArtist,
                expectedDuration = targetDurationSeconds
            )

            if (score > highestScore && score >= TrackMatching.MIN_MATCH_SCORE) {
                highestScore = score
                bestCandidate = TrackCandidate(
                    trackId = trackId,
                    title = itemTitle,
                    artist = itemArtist,
                    durationSeconds = itemDuration,
                    score = score
                )
            }
        }
        return bestCandidate
    }

    private fun searchBestCandidate(
        query: String,
        cleanTitle: String,
        cleanArtist: String,
        targetDurationSeconds: Long?
    ): TrackCandidate? {
        // 1. First Priority: Direct official Qobuz catalog search via authenticated pool tokens
        val directCand = searchQobuzCatalogDirect(query, cleanTitle, cleanArtist, targetDurationSeconds)
            ?: (if (cleanArtist.isNotBlank()) searchQobuzCatalogDirect(cleanTitle, cleanTitle, cleanArtist, targetDurationSeconds) else null)
        if (directCand != null) {
            return directCand
        }

        // 2. Second Priority: Fallback via configured community gateway first, then direct source pool APIs
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
        val candidateBases = mutableListOf<String>()
        if (isGatewayActive()) {
            candidateBases.add(communityGatewayBase)
        }
        candidateBases.addAll(SourcePoolAccountManager.getQobuzApiBaseUrls())

        for (base in candidateBases.distinct()) {
            val url = "$base/api/get-music?q=$encodedQuery&offset=0"
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
                    .header("Token-Country", "JP")
                    .header("Accept", "application/json")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (base == communityGatewayBase) {
                            SourcePoolClient.notifyGatewayFailure()
                        }
                        return@use
                    }
                    val body = response.body.string()
                    if (body.isBlank()) return@use

                    val tracksArray = extractTracksArray(body) ?: return@use
                    val cand = parseBestCandidateFromTracksArray(tracksArray, cleanTitle, cleanArtist, targetDurationSeconds)
                    if (cand != null) {
                        return cand
                    }
                }
            } catch (e: Exception) {
                if (base == communityGatewayBase) {
                    SourcePoolClient.notifyGatewayFailure()
                }
                Log.w(TAG, "Search query error against $base: ${e.message}")
            }
        }
        return null
    }

    private fun extractTracksArray(jsonStr: String): JSONArray? {
        return try {
            val trimmed = jsonStr.trim()
            if (trimmed.startsWith("[")) {
                return JSONArray(trimmed)
            }
            val obj = JSONObject(trimmed)
            val dataObj = obj.optJSONObject("data") ?: obj
            dataObj.optJSONObject("tracks")?.optJSONArray("items")
                ?: dataObj.optJSONArray("tracks")
                ?: dataObj.optJSONArray("items")
                ?: obj.optJSONObject("tracks")?.optJSONArray("items")
                ?: obj.optJSONArray("tracks")
                ?: obj.optJSONArray("data")
        } catch (e: Exception) {
            null
        }
    }

    private fun fetchDownloadStream(trackId: String, quality: Int): LosslessStreamResult? {
        val candidateBases = mutableListOf<String>()
        if (isGatewayActive()) {
            candidateBases.add(communityGatewayBase)
        }
        candidateBases.addAll(SourcePoolAccountManager.getQobuzApiBaseUrls())

        for (base in candidateBases.distinct()) {
            val url = "$base/api/download-music?track_id=$trackId&quality=$quality"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
                .header("Token-Country", "JP")
                .header("Accept", "application/json")
                .get()
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (base == communityGatewayBase) {
                            SourcePoolClient.notifyGatewayFailure()
                        }
                        return@use
                    }
                    val body = response.body.string()
                    if (body.isBlank()) return@use

                    val json = JSONObject(body)
                    val isSample = json.optBoolean("sample", false) || json.optBoolean("preview", false)

                    val streamUrl = json.optString("url").takeIf { it.isNotBlank() }
                        ?: json.optJSONObject("data")?.optString("url")
                        ?: return@use

                    if (!streamUrl.startsWith("http://") && !streamUrl.startsWith("https://")) {
                        return@use
                    }

                    // Reject preview snippets (e.g. 10s range=20-30 preview clip from Qobuz)
                    if (isSample || streamUrl.contains("range=") || streamUrl.contains("preview")) {
                        Log.d(TAG, "Track $trackId is sample/preview clip, discarding")
                        return@use
                    }

                    val bitDepth = if (quality >= 7) 24 else 16
                    val sampleRate = if (quality == 27) 192000 else if (quality == 7) 96000 else 44100
                    val tag = if (quality >= 7) "FLAC • 24-bit / ${sampleRate / 1000} kHz" else "FLAC • 16-bit / 44.1 kHz"

                    return LosslessStreamResult(
                        url = streamUrl,
                        formatTag = tag,
                        trackId = trackId,
                        bitDepth = bitDepth,
                        sampleRateHz = sampleRate,
                        providerName = "Qobuz Studio"
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Download stream fetch error for $trackId against $base: ${e.message}")
            }
        }
        return null
    }

    private fun fetchDownloadDirect(
        token: QobuzToken,
        trackId: String,
        formatId: Int
    ): LosslessStreamResult? {
        val ts = System.currentTimeMillis() / 1000L
        val sig = md5("trackgetFileUrlformat_id${formatId}intentstreamtrack_id$trackId$ts${token.appSecret}")
        val qobuzBase = BuildConfig.QOBUZ_API_URL.trim().trimEnd('/')
        if (qobuzBase.isBlank()) return null
        val url = "$qobuzBase/track/getFileUrl" +
                "?request_ts=$ts&request_sig=$sig&track_id=$trackId&format_id=$formatId&intent=stream&app_id=${token.appId}"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
            .header("Accept", "application/json")
            .header("X-App-Id", token.appId)
            .header("X-User-Auth-Token", token.token)
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    handleQobuzAuthFailure(token, response.code)
                    return null
                }
                val body = response.body.string()
                if (body.isBlank()) return null
                val root = JSONObject(body)
                val streamUrl = root.optString("url").takeIf { it.startsWith("http") } ?: return null
                val isPreview = root.optBoolean("sample", false) || root.optBoolean("preview", false) || streamUrl.contains("range=")
                if (isPreview) return null

                val bitDepth = root.optInt("bit_depth", if (formatId >= 7) 24 else 16)
                val sampleRateDouble = root.optDouble("sampling_rate", 0.0)
                val sampleRate = if (sampleRateDouble > 0) (sampleRateDouble * 1000).toInt() else if (formatId == 27) 192000 else if (formatId == 7) 96000 else 44100
                val tag = if (bitDepth > 16 || sampleRate > 44100) "FLAC • ${bitDepth}-bit / ${sampleRate / 1000} kHz" else "FLAC • 16-bit / 44.1 kHz"

                LosslessStreamResult(
                    url = streamUrl,
                    formatTag = tag,
                    trackId = trackId,
                    bitDepth = bitDepth,
                    sampleRateHz = sampleRate,
                    providerName = "Qobuz Studio (Direct FLAC)"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Direct Qobuz download error for $trackId: ${e.message}")
            null
        }
    }

    private fun handleQobuzAuthFailure(token: QobuzToken, statusCode: Int) {
        if (statusCode == 401 || statusCode == 403) {
            token.poolId?.let {
                SourcePoolAccountManager.noteAccountFailure("qobuz", it)
                SourcePoolAccountManager.reportAccount("qobuz", it, "http_$statusCode")
            }
        }
    }

    private fun md5(input: String): String {
        val digest = java.security.MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Scores candidate match using hardened TrackMatching engine.
     */
     private fun scoreMatch(
         candidateTitle: String,
         candidateArtist: String,
         candidateDuration: Long?,
         expectedTitle: String,
         expectedArtist: String,
         expectedDuration: Long?
     ): Int {
         val wantedArtists = if (expectedArtist.isNotBlank()) listOf(expectedArtist) else emptyList()
         val wantedDurationMs = expectedDuration?.takeIf { it > 0 }?.times(1000L)
         val candidateDurationMs = candidateDuration?.takeIf { it > 0 }?.times(1000L)
         return TrackMatching.score(
             wantedTitle = expectedTitle,
             wantedArtists = wantedArtists,
             candidateTitle = candidateTitle,
             candidateArtist = candidateArtist,
             wantedDurationMs = wantedDurationMs,
             candidateDurationMs = candidateDurationMs
         )
     }

    private fun cleanTrackTitle(title: String): String {
        return title
            .replace(Regex("(?i)\\s*\\(official\\s*(music)?\\s*video\\)"), "")
            .replace(Regex("(?i)\\s*\\[official\\s*(music)?\\s*video\\]"), "")
            .replace(Regex("(?i)\\s*\\(official\\s*audio\\)"), "")
            .replace(Regex("(?i)\\s*\\[official\\s*audio\\]"), "")
            .replace(Regex("(?i)\\s*\\(lyrics?\\s*video\\)"), "")
            .replace(Regex("(?i)\\s*\\[lyrics?\\s*video\\]"), "")
            .replace(Regex("(?i)\\s*\\(visualizer\\)"), "")
            .replace(Regex("(?i)\\s*\\[visualizer\\]"), "")
            .replace(Regex("(?i)\\s*\\(audio\\)"), "")
            .replace(Regex("(?i)\\s*\\[audio\\]"), "")
            .replace(Regex("(?i)\\s*\\(hd\\)"), "")
            .replace(Regex("(?i)\\s*\\(4k\\)"), "")
            .replace(Regex("(?i)\\s*\\[4k\\]"), "")
            .replace(Regex("(?i)\\s+by\\s+.*$"), "")
            .trim()
    }

    private fun cleanArtistName(artist: String): String {
        return artist
            .replace(Regex("(?i)\\s*-\\s*topic$"), "")
            .replace(Regex("(?i)\\s*vevo$"), "")
            .trim()
    }

    private fun normalize(str: String): String {
        val normalized = Normalizer.normalize(str, Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private suspend fun resolveDeezerStream(
        rawTitle: String,
        rawArtist: String,
        durationSeconds: Long?,
        context: android.content.Context?,
        skipCommunityPool: Boolean = false
    ): LosslessStreamResult? {
        val cleanTitle = cleanTrackTitle(rawTitle)
        val cleanArtist = cleanArtistName(rawArtist)
        val customArl = context?.let { com.codetrio.spatialflow.util.QualityModeSelector.getDeezerArl(it) }

        val candidateArls = mutableListOf<String>()
        if (!customArl.isNullOrBlank()) {
            candidateArls.add(customArl)
        }
        if (!skipCommunityPool) {
            candidateArls.addAll(SourcePoolAccountManager.getDeezerArls())
        }
        Log.d(TAG, "Resolving Deezer for \"$cleanTitle\" (candidate ARLs: ${candidateArls.size})")

        for (arl in candidateArls) {
            val res = com.codetrio.spatialflow.data.deezer.DeezerAudioProvider.resolve(
                title = cleanTitle,
                artist = cleanArtist,
                durationSeconds = durationSeconds,
                customArl = arl
            )
            if (res != null) {
                val isPersonal = (arl == customArl)
                val tag = if (res.mimeType.contains("flac", ignoreCase = true)) "FLAC • 16-bit / 44.1 kHz" else "MP3 • 320 kbps"
                return LosslessStreamResult(
                    url = res.uri,
                    formatTag = tag,
                    trackId = "deezer",
                    bitDepth = res.bitDepth ?: 16,
                    sampleRateHz = res.sampleRate ?: 44100,
                    providerName = if (isPersonal) "Deezer FLAC (User)" else "Deezer FLAC (Pool)",
                    isCommunityPool = !isPersonal
                )
            }
        }

        return null
    }

    private suspend fun resolveTidalStream(
        rawTitle: String,
        rawArtist: String,
        durationSeconds: Long?,
        preferHiRes: Boolean,
        context: android.content.Context?,
        skipCommunityPool: Boolean = false
    ): LosslessStreamResult? {
        val cleanTitle = cleanTrackTitle(rawTitle)
        val cleanArtist = cleanArtistName(rawArtist)
        val artistsList = if (cleanArtist.isNotBlank()) listOf(cleanArtist) else emptyList()
        val durationMs = durationSeconds?.times(1000L)

        // Quality fallback chain — gracefully degrades if account tier doesn't support top quality
        val qualityChain = if (preferHiRes) {
            listOf("HI_RES_LOSSLESS", "HI_RES", "LOSSLESS")
        } else {
            listOf("LOSSLESS", "HIGH")
        }

        // 1. Priority A: User's authenticated Tidal account if logged in
        val userAccessToken = context?.let { com.codetrio.spatialflow.util.QualityModeSelector.getTidalAccessToken(it) }
        if (!userAccessToken.isNullOrBlank()) {
            for (quality in qualityChain) {
                val direct = com.codetrio.spatialflow.data.tidal.TidalAccountManager.resolveDirectStream(
                    accessToken = userAccessToken,
                    title = cleanTitle,
                    artists = artistsList,
                    durationMs = durationMs,
                    audioQuality = quality
                )
                if (direct != null) {
                    val isFlac = direct.mimeType.contains("flac", ignoreCase = true) ||
                        direct.codecs.contains("flac", ignoreCase = true)

                    if (preferHiRes && !isFlac) {
                        Log.d(TAG, "User Tidal stream for \"$cleanTitle\" is lossy (${direct.mimeType}, ${direct.codecs}); skipping in Hi-Res mode")
                        continue
                    }

                    val realSampleRate = direct.sampleRate ?: 44100
                    val realBitDepth = direct.bitDepth ?: 16
                    val isHiRes = realBitDepth > 16 || realSampleRate > 44100
                    val tag = when {
                        !isFlac -> "AAC • 320 kbps"
                        realSampleRate >= 176400 -> "FLAC • ${realBitDepth}-bit / ${realSampleRate / 1000} kHz"
                        isHiRes -> "FLAC • ${realBitDepth}-bit / ${realSampleRate / 1000} kHz"
                        else -> "FLAC • 16-bit / 44.1 kHz"
                    }
                    return LosslessStreamResult(
                        url = direct.uri,
                        formatTag = tag,
                        trackId = "tidal_direct",
                        bitDepth = if (isFlac) realBitDepth else 16,
                        sampleRateHz = realSampleRate,
                        providerName = if (isFlac) "Tidal Direct" else "Tidal Direct (Lossy AAC)",
                        isCommunityPool = false
                    )
                }
            }
        }

        // If daily quota reached, leased community pool accounts are completely skipped
        if (skipCommunityPool) {
            return null
        }

        // 2. Priority B: Leased Tidal credentials from SourcePool
        val poolAccounts = SourcePoolAccountManager.getTidalAccounts()
        Log.d(TAG, "Resolving Tidal for \"$cleanTitle\" (candidate pool accounts: ${poolAccounts.size})")
        for (account in poolAccounts) {
            if (isTidalTokenInCooldown(account.token) || SourcePoolAccountManager.isAccountInCooldown("tidal", account.id)) {
                Log.d(TAG, "Skipping Tidal pool account (${account.token.take(8)}...) due to active cooldown")
                continue
            }
            if (com.codetrio.spatialflow.data.tidal.TidalAccountManager.isAccessTokenExpired(account.token, marginSecs = 0L)) {
                SourcePoolAccountManager.noteAccountFailure("tidal", account.id)
                SourcePoolAccountManager.reportAccount("tidal", account.id, "expired")
                continue
            }
            for (quality in qualityChain) {
                val direct = com.codetrio.spatialflow.data.tidal.TidalAccountManager.resolveDirectStream(
                    accessToken = account.token,
                    title = cleanTitle,
                    artists = artistsList,
                    durationMs = durationMs,
                    audioQuality = quality,
                    countryCode = account.countryCode ?: "NZ",
                    cacheDir = context?.cacheDir,
                    poolAccountId = account.id
                )
                if (direct != null) {
                    SourcePoolAccountManager.noteAccountSuccess("tidal", account.id)
                    val isFlac = direct.mimeType.contains("flac", ignoreCase = true) ||
                        direct.codecs.contains("flac", ignoreCase = true)

                    if (preferHiRes && !isFlac) {
                        Log.d(TAG, "Pool Tidal stream for \"$cleanTitle\" is lossy (${direct.mimeType}, ${direct.codecs}); skipping in Hi-Res mode")
                        continue
                    }

                    val realSampleRate = direct.sampleRate ?: 44100
                    val realBitDepth = direct.bitDepth ?: 16
                    val isHiRes = realBitDepth > 16 || realSampleRate > 44100
                    val tag = when {
                        !isFlac -> "AAC • 320 kbps"
                        realSampleRate >= 176400 -> "FLAC • ${realBitDepth}-bit / ${realSampleRate / 1000} kHz"
                        isHiRes -> "FLAC • ${realBitDepth}-bit / ${realSampleRate / 1000} kHz"
                        else -> "FLAC • 16-bit / 44.1 kHz"
                    }
                    return LosslessStreamResult(
                        url = direct.uri,
                        formatTag = tag,
                        trackId = "tidal_pool",
                        bitDepth = if (isFlac) realBitDepth else 16,
                        sampleRateHz = realSampleRate,
                        providerName = if (isFlac) "Tidal Community Pool" else "Tidal (Lossy AAC)",
                        isCommunityPool = true
                    )
                }
            }
        }

        return null
    }

    private fun buildCacheKey(
        videoId: String,
        title: String,
        artist: String,
        preferHiRes: Boolean,
        pipelineKey: String
    ): String {
        val identifier = if (videoId.isNotBlank()) "vid:$videoId" else "${normalize(artist)}:${normalize(title)}"
        return "$identifier:$pipelineKey:${if (preferHiRes) "hires" else "std"}"
    }

    /**
     * Pre-warms the Muzo Data API catalog queue with YouTube video IDs.
     */
    fun enqueueCatalogTracks(videoIds: List<String>) {
        com.codetrio.spatialflow.data.muzo.MuzoApiClient.addTracksToCatalog(videoIds)
    }

    fun clearCache() {
        cache.evictAll()
    }
}
