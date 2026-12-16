package com.codetrio.spatialflow.data.sourcepool

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.data.sourcepool.adaptive.AdaptiveEndpointRegistry
import com.codetrio.spatialflow.data.sourcepool.adaptive.AdaptiveStreamScraper
import com.codetrio.spatialflow.util.ConsoleLogger
import com.codetrio.spatialflow.util.QualityModeSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * High-fidelity lossless audio provider integrating the Monochrome ecosystem
 * backed by the AdaptiveEndpointRegistry and AdaptiveStreamScraper.
 *
 * Automatically benchmarks, monitors, learns endpoint performance, isolates dead hosts,
 * and dynamically extracts lossless audio streams across any mirror format.
 */
object MonochromeStreamProvider {

    private const val TAG = "MonochromeProvider"
    private const val PROVIDER_ID = "monochrome"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(com.codetrio.spatialflow.data.network.FastFallbackDns)
            .connectTimeout(1200, TimeUnit.MILLISECONDS)
            .readTimeout(1800, TimeUnit.MILLISECONDS)
            .callTimeout(2000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    data class MonochromeCandidate(
        val trackId: String,
        val title: String,
        val artist: String,
        val durationMs: Long?,
        val isrc: String? = null
    )

    /**
     * Resolves all candidate endpoint URLs configured via ENV / local.properties or user setting.
     * If no endpoints are configured, returns an empty list (safe zero-overhead check).
     */
    fun getCandidateEndpoints(context: Context? = null): List<String> {
        val custom = context?.let { QualityModeSelector.getMonochromeCustomInstance(it) }
        val primary = BuildConfig.MONOCHROME_API_URL
        val mirrors = BuildConfig.MONOCHROME_MIRRORS
        return AdaptiveEndpointRegistry.parseCandidateUrls(custom, primary, mirrors)
    }

    /**
     * Check if Monochrome has any operable endpoints available.
     */
    fun isConfigured(context: Context? = null): Boolean {
        return getCandidateEndpoints(context).isNotEmpty()
    }

    /**
     * Resolves a direct FLAC stream from Monochrome using adaptive endpoint ranking and stream extraction.
     */
    suspend fun resolveStream(
        title: String,
        artist: String? = null,
        durationSeconds: Long? = null,
        preferHiRes: Boolean = false,
        context: Context? = null
    ): LosslessStreamResult? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanTrackTitle(title)
        val cleanArtist = cleanArtistName(artist.orEmpty())
        if (cleanTitle.isBlank()) return@withContext null

        val rawCandidates = getCandidateEndpoints(context)
        if (rawCandidates.isEmpty()) {
            return@withContext null
        }

        // Retrieve endpoints ordered by learned health, latency (EMA), and failure rates
        val rankedEndpoints = AdaptiveEndpointRegistry.getRankedEndpoints(PROVIDER_ID, rawCandidates)
            .filter { AdaptiveEndpointRegistry.isHealthy(PROVIDER_ID, it) }
        if (rankedEndpoints.isEmpty()) return@withContext null

        val wantedArtists = if (cleanArtist.isNotBlank()) listOf(cleanArtist) else emptyList()
        val wantedDurationMs = durationSeconds?.takeIf { it > 0 }?.times(1000L)
        val searchQuery = if (cleanArtist.isNotBlank()) "$cleanTitle $cleanArtist" else cleanTitle

        Log.d(TAG, "Resolving Monochrome stream for: \"$searchQuery\" across ${rankedEndpoints.size} ranked mirror(s)")

        val qualities = if (preferHiRes) {
            listOf("HI_RES_LOSSLESS", "HI_RES", "LOSSLESS")
        } else {
            listOf("LOSSLESS")
        }

        for (endpoint in rankedEndpoints) {
            val startTime = SystemClock.elapsedRealtime()
            try {
                var candidates = searchCandidates(endpoint, searchQuery)
                // Only retry secondary search if endpoint is healthy and returned valid empty data (not error/HTML)
                if (candidates.isEmpty() && cleanArtist.isNotBlank() && AdaptiveEndpointRegistry.isHealthy(PROVIDER_ID, endpoint)) {
                    candidates = searchCandidates(endpoint, cleanTitle)
                }

                if (candidates.isEmpty()) {
                    // Try next mirror
                    continue
                }

                // Candidate scoring
                val scoredCandidate = candidates
                    .map { cand ->
                        val score = TrackMatching.score(
                            wantedTitle = cleanTitle,
                            wantedArtists = wantedArtists,
                            candidateTitle = cand.title,
                            candidateArtist = cand.artist,
                            wantedDurationMs = wantedDurationMs,
                            candidateDurationMs = cand.durationMs
                        )
                        cand to score
                    }
                    .filter { it.second >= TrackMatching.MIN_MATCH_SCORE }
                    .maxByOrNull { it.second }

                if (scoredCandidate == null) continue

                val best = scoredCandidate.first
                Log.d(TAG, "Monochrome strict match \"${best.title}\" (id=${best.trackId}, score=${scoredCandidate.second}) via $endpoint")

                // Extract stream across quality tiers
                for (quality in qualities) {
                    val streamResult = fetchAndScrapeStream(endpoint, best.trackId, quality)
                    if (streamResult != null) {
                        val elapsed = SystemClock.elapsedRealtime() - startTime
                        AdaptiveEndpointRegistry.noteSuccess(PROVIDER_ID, endpoint, elapsed)
                        ConsoleLogger.stream("⚡ Monochrome FLAC stream acquired [${streamResult.formatTag}] via $endpoint (${elapsed}ms)")
                        return@withContext streamResult
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Monochrome mirror $endpoint failed: ${e.message}")
                AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, -1, e.message)
            }
        }

        null
    }

    private fun searchCandidates(endpoint: String, query: String): List<MonochromeCandidate> {
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
        val url = "$endpoint/search/?s=$encodedQuery&limit=10"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME} (Android)")
            .header("Accept", "application/json, text/html, */*")
            .get()
            .build()

        val startTime = SystemClock.elapsedRealtime()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val elapsed = SystemClock.elapsedRealtime() - startTime
                if (!response.isSuccessful) {
                    AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, response.code)
                    return emptyList()
                }

                val contentType = response.header("Content-Type")?.lowercase(java.util.Locale.ROOT).orEmpty()
                if (contentType.contains("text/html")) {
                    // Endpoint returns web page, not JSON API
                    AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, 415, "Non-API HTML content")
                    return emptyList()
                }

                val body = response.body.string()
                if (body.isBlank() || (!body.trim().startsWith("{") && !body.trim().startsWith("["))) {
                    AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, response.code, "Empty or invalid body")
                    return emptyList()
                }

                AdaptiveEndpointRegistry.noteSuccess(PROVIDER_ID, endpoint, elapsed)
                parseCandidatesJson(body)
            }
        } catch (e: Exception) {
            Log.d(TAG, "Search error on $endpoint: ${e.message}")
            AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, -1, e.message)
            emptyList()
        }
    }

    private fun parseCandidatesJson(body: String): List<MonochromeCandidate> {
        val results = mutableListOf<MonochromeCandidate>()
        val trimmed = body.trim()

        val itemsArray: JSONArray? = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else if (trimmed.startsWith("{")) {
            val root = JSONObject(trimmed)
            root.optJSONArray("results")
                ?: root.optJSONArray("data")
                ?: root.optJSONObject("data")?.optJSONArray("items")
                ?: root.optJSONObject("tracks")?.optJSONArray("items")
                ?: root.optJSONArray("tracks")
        } else {
            null
        }

        if (itemsArray == null) return emptyList()

        for (i in 0 until itemsArray.length()) {
            val item = itemsArray.optJSONObject(i) ?: continue
            val trackObj = item.optJSONObject("track") ?: item

            val id = trackObj.optString("id").takeIf { it.isNotBlank() }
                ?: item.optString("id")
            if (id.isBlank()) continue

            val title = trackObj.optString("title").takeIf { it.isNotBlank() }
                ?: trackObj.optString("name")
            if (title.isBlank()) continue

            val artistName = trackObj.optJSONObject("artist")?.optString("name")
                ?: trackObj.optString("artist").takeIf { it.isNotBlank() }
                ?: trackObj.optJSONArray("artists")?.optJSONObject(0)?.optString("name")
                ?: ""

            val rawDuration = trackObj.optLong("duration", 0L)
            val durationMs = if (rawDuration > 10000L) rawDuration else if (rawDuration > 0) rawDuration * 1000L else null
            val isrc = trackObj.optString("isrc").takeIf { it.isNotBlank() }

            results.add(
                MonochromeCandidate(
                    trackId = id,
                    title = title,
                    artist = artistName,
                    durationMs = durationMs,
                    isrc = isrc
                )
            )
        }

        return results
    }

    private fun fetchAndScrapeStream(endpoint: String, trackId: String, quality: String): LosslessStreamResult? {
        val encodedId = URLEncoder.encode(trackId, StandardCharsets.UTF_8.toString())
        val url = "$endpoint/track/?id=$encodedId&quality=$quality"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME} (Android)")
            .header("Accept", "application/json, text/html, */*")
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, response.code)
                    return null
                }

                val body = response.body.string()
                if (body.isBlank()) return null

                // Dynamically scrape & extract lossless audio stream from JSON or HTML
                val extracted = AdaptiveStreamScraper.extractStreamFromBody(body, quality)
                if (extracted == null || extracted.url.isBlank()) return null

                if (LosslessStreamResolver.isUrlBlacklisted(extracted.url)) {
                    return null
                }

                val isHiRes = extracted.bitDepth > 16 || extracted.sampleRateHz > 44100
                val tag = if (isHiRes) {
                    "FLAC • ${extracted.bitDepth}-bit / ${extracted.sampleRateHz / 1000} kHz"
                } else {
                    "FLAC • 16-bit / 44.1 kHz"
                }

                LosslessStreamResult(
                    url = extracted.url,
                    formatTag = tag,
                    trackId = trackId,
                    bitDepth = extracted.bitDepth,
                    sampleRateHz = extracted.sampleRateHz,
                    providerName = "Monochrome",
                    isCommunityPool = false
                )
            }
        } catch (e: Exception) {
            Log.d(TAG, "Error fetching stream for $trackId from $endpoint: ${e.message}")
            AdaptiveEndpointRegistry.noteFailure(PROVIDER_ID, endpoint, -1, e.message)
            null
        }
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
}
