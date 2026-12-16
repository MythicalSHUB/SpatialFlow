package com.codetrio.spatialflow.data.sourcepool

import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.util.ConsoleLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Direct lossless provider integrating Muzo Lossless / MLS (muzo-bot-1.onrender.com).
 * Resolves direct FLAC streams using exact YouTube Video ID matching and pre-warms backend cache.
 */
object MlsLosslessProvider {

    private const val TAG = "MlsLosslessProvider"

    private val BASE_URL: String
        get() = BuildConfig.MUZO_API_URL.trim().trimEnd('/')

    fun isConfigured(): Boolean = BASE_URL.isNotBlank()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Track IDs already sent to /api/stream/add to prevent spamming the queue endpoint
    private val enqueuedIds = ConcurrentHashMap.newKeySet<String>()

    private val httpClient: OkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .callTimeout(4000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Resolves a direct FLAC stream from Muzo using the YouTube video ID.
     * Returns null if not cached/processing, or on network failure.
     */
    suspend fun resolveStream(videoId: String): LosslessStreamResult? = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank() || BASE_URL.isBlank()) return@withContext null

        val encodedId = URLEncoder.encode(cleanId, StandardCharsets.UTF_8.toString())
        val url = "$BASE_URL/api/stream?id=$encodedId"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME} (Android)")
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.d(TAG, "Muzo stream request returned HTTP ${response.code} for $cleanId")
                    if (response.code != 404) {
                        enqueueTracks(listOf(cleanId))
                    }
                    return@withContext null
                }

                val body = response.body.string()
                if (body.isBlank() || !body.trim().startsWith("{")) return@withContext null

                val json = JSONObject(body)
                val candidates = mutableListOf<String>()

                val rawLossless = json.optString("lossless").trim()
                if (rawLossless.isNotBlank() && rawLossless != "0" && !rawLossless.equals("null", ignoreCase = true)) {
                    candidates.add(rawLossless)
                }

                val cdnsObj = json.optJSONObject("cdns")
                val losslessArray = cdnsObj?.optJSONArray("lossless")
                if (losslessArray != null) {
                    for (i in 0 until losslessArray.length()) {
                        val cdnUrl = losslessArray.optString(i).trim()
                        if (cdnUrl.isNotBlank() && !candidates.contains(cdnUrl)) {
                            candidates.add(cdnUrl)
                        }
                    }
                }

                // Prioritize known reliable edge nodes (odd-frog, solitary-sunset, velamhere, broken-sunset)
                // ahead of known problematic/403 nodes (calm-bread)
                val sortedCandidates = candidates
                    .filter { (it.startsWith("http://") || it.startsWith("https://")) && !it.contains("range=") }
                    .sortedBy { url -> if (url.contains("calm-bread")) 1 else 0 }

                for (candUrl in sortedCandidates) {
                    if (verifyCandidate(candUrl)) {
                        ConsoleLogger.stream("⚡ Muzo Lossless FLAC stream acquired for $cleanId")
                        return@withContext LosslessStreamResult(
                            url = candUrl,
                            formatTag = "FLAC • 16-bit / 44.1 kHz",
                            trackId = cleanId,
                            bitDepth = 16,
                            sampleRateHz = 44100,
                            providerName = "Muzo Lossless"
                        )
                    } else {
                        Log.d(TAG, "Muzo CDN mirror rejected by probe: $candUrl")
                        LosslessStreamResolver.markUrlFailed(candUrl)
                    }
                }

                Log.d(TAG, "Muzo stream for $cleanId not ready or mirrors failed. Triggering enqueue.")
                enqueueTracks(listOf(cleanId))
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Muzo resolveStream failed for $cleanId: ${e.message}")
            null
        }
    }

    private fun verifyCandidate(url: String): Boolean {
        if (LosslessStreamResolver.isUrlBlacklisted(url)) return false
        val probeClient = httpClient.newBuilder()
            .connectTimeout(1200, TimeUnit.MILLISECONDS)
            .readTimeout(1200, TimeUnit.MILLISECONDS)
            .callTimeout(1500, TimeUnit.MILLISECONDS)
            .build()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
            .header("Range", "bytes=0-100")
            .get()

        val muzoKey = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.getApiKey()
        if (muzoKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $muzoKey")
            reqBuilder.header("X-API-Key", muzoKey)
        }

        return try {
            probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code in 200..399
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Pre-warms the Muzo backend queue with YouTube video IDs using /api/stream/add.
     * Enqueues against both the open official Muzo Data edge engine (data.kouzu.in)
     * and the MLS backend to ensure rapid catalog availability.
     */
    fun enqueueTracks(videoIds: List<String>) {
        val toEnqueue = videoIds.map { it.trim() }.filter { it.isNotBlank() && enqueuedIds.add(it) }
        if (toEnqueue.isEmpty()) return

        scope.launch {
            try {
                toEnqueue.chunked(10).forEach { batch ->
                    val encodedBatch = URLEncoder.encode(batch.joinToString(","), StandardCharsets.UTF_8.toString())

                    // 1. Queue to configured Muzo Data edge engine if available
                    val muzoDataBaseUrl = com.codetrio.spatialflow.data.muzo.MuzoApiClient.BASE_URL
                    if (muzoDataBaseUrl.isNotBlank()) {
                        val kouzuUrl = "$muzoDataBaseUrl/api/v1/stream/add?id=$encodedBatch"
                        val kouzuReq = Request.Builder()
                            .url(kouzuUrl)
                            .header("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME} (Android)")
                            .get()
                            .build()
                        try {
                            httpClient.newCall(kouzuReq).execute().close()
                        } catch (_: Exception) {}
                    }

                    // 2. Queue to MLS backend if configured
                    if (BASE_URL.isNotBlank()) {
                        val mlsUrl = "$BASE_URL/api/stream/add?id=$encodedBatch"
                        val mlsReq = Request.Builder()
                            .url(mlsUrl)
                            .header("User-Agent", "SpatialFlow/${BuildConfig.VERSION_NAME} (Android)")
                            .header("Accept", "application/json")
                            .get()
                            .build()
                        httpClient.newCall(mlsReq).execute().use { response ->
                            if (response.isSuccessful) {
                                Log.d(TAG, "Successfully enqueued ${batch.size} track(s) to Muzo MLS backend")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to enqueue tracks to Muzo: ${e.message}")
            }
        }
    }

    fun clearCache() {
        enqueuedIds.clear()
    }
}
