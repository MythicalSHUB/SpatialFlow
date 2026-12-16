package com.codetrio.spatialflow.data.sourcepool.extensions

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.util.ConsoleLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * High-performance, zero-allocation client for communicating with external lossless addons.
 * Features:
 * - Aggressive connection pooling for low-latency queries
 * - Stream short-circuiting: if search contains direct streamURL, avoids /stream round-trip
 * - Circuit breaker: cooldown upon encountering HTTP 429
 * - Safe duration matching (±4 seconds tolerance)
 */
object SpatialAddonEngine {

    private const val TAG = "SpatialAddonEngine"

    private val httpClient: OkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .callTimeout(5000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val userAgent = "SpatialFlow/${BuildConfig.VERSION_NAME} (Android; Audiophile)"

    // Circuit breaker cooldown tracker (Addon BaseUrl -> Cooldown End Time Ms)
    private val rateLimitCooldowns = ConcurrentHashMap<String, Long>()

    fun normalizeUrl(raw: String): String {
        var trimmed = raw.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            trimmed = "https://$trimmed"
        }
        trimmed = trimmed.trimEnd('/')
        if (trimmed.endsWith("/manifest.json")) {
            trimmed = trimmed.substringBeforeLast("/manifest.json")
        }
        return trimmed.trimEnd('/')
    }

    private fun isRateLimited(baseUrl: String): Boolean {
        val cooldownEnd = rateLimitCooldowns[baseUrl] ?: return false
        return if (System.currentTimeMillis() < cooldownEnd) {
            true
        } else {
            rateLimitCooldowns.remove(baseUrl)
            false
        }
    }

    /**
     * Probes an addon endpoint by querying /manifest.json (or /search?q=probe fallback),
     * records round-trip latency, and parses capabilities.
     */
    suspend fun verifyEndpoint(rawUrl: String): Result<SpatialAddonDescriptor> = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeUrl(rawUrl)
        if (cleanUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty addon URL"))

        val manifestUrl = "$cleanUrl/manifest.json"
        val startNanos = SystemClock.elapsedRealtimeNanos()

        val req = Request.Builder()
            .url(manifestUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            httpClient.newCall(req).execute().use { response ->
                val latencyMs = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000L

                if (response.isSuccessful) {
                    val body = response.body.string()
                    val json = JSONObject(body)
                    val id = json.optString("id", Uri.parse(cleanUrl).host ?: cleanUrl)
                    val name = json.optString("name").ifBlank { id }
                    val version = json.optString("version", "1.0")

                    val qualities = mutableListOf<String>()
                    val settingsArray = json.optJSONArray("settings")
                    if (settingsArray != null) {
                        for (i in 0 until settingsArray.length()) {
                            val settingObj = settingsArray.optJSONObject(i)
                            if (settingObj?.optString("key") == "quality") {
                                val opts = settingObj.optJSONArray("options")
                                if (opts != null) {
                                    for (j in 0 until opts.length()) {
                                        val optObj = opts.optJSONObject(j)
                                        val valStr = optObj?.optString("value") ?: opts.optString(j)
                                        if (valStr.isNotBlank()) qualities.add(valStr)
                                    }
                                }
                            }
                        }
                    }

                    val allowDownloads = json.optBoolean("allowDownloads", true)
                    val desc = SpatialAddonDescriptor(
                        id = id,
                        name = name,
                        version = version,
                        baseUrl = cleanUrl,
                        isEnabled = true,
                        preferredQuality = qualities.firstOrNull(),
                        availableQualities = qualities,
                        supportsDolbyAtmos = body.contains("atmos", ignoreCase = true) || body.contains("dolby", ignoreCase = true),
                        supportsHiRes = body.contains("hires", ignoreCase = true) || body.contains("24-bit", ignoreCase = true),
                        allowDownloads = allowDownloads,
                        pingLatencyMs = latencyMs
                    )
                    return@withContext Result.success(desc)
                }
            }
        } catch (_: Exception) {
            // Fallback: Test if search responds
        }

        // Secondary verification probe
        try {
            val probeUrl = "$cleanUrl/search?q=probe"
            val startProbe = SystemClock.elapsedRealtimeNanos()
            val probeReq = Request.Builder()
                .url(probeUrl)
                .header("User-Agent", userAgent)
                .get()
                .build()

            httpClient.newCall(probeReq).execute().use { response ->
                val latencyMs = (SystemClock.elapsedRealtimeNanos() - startProbe) / 1_000_000L
                if (response.code in 200..299 || response.code == 404) {
                    val host = Uri.parse(cleanUrl).host ?: cleanUrl
                    val desc = SpatialAddonDescriptor(
                        id = host,
                        name = host,
                        version = "1.0",
                        baseUrl = cleanUrl,
                        isEnabled = true,
                        pingLatencyMs = latencyMs
                    )
                    return@withContext Result.success(desc)
                }
            }
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        Result.failure(IllegalStateException("Endpoint unreachable"))
    }

    /**
     * Resolves an audio stream from an active addon for the given song parameters.
     */
    suspend fun resolveTrack(
        addon: SpatialAddonDescriptor,
        title: String,
        artist: String,
        targetDurationSeconds: Long? = null
    ): SpatialAddonStreamResult? = withContext(Dispatchers.IO) {
        val baseUrl = addon.baseUrl
        if (isRateLimited(baseUrl) || !addon.isEnabled) return@withContext null

        val targetSec = targetDurationSeconds?.toInt() ?: 0
        val query = if (artist.isNotBlank()) "$title $artist" else title
        val encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.toString())
        val qualityParam = addon.preferredQuality?.let { "&quality=${URLEncoder.encode(it, StandardCharsets.UTF_8.toString())}" } ?: ""

        val searchUrl = "$baseUrl/search?q=$encodedQuery$qualityParam"
        val searchReq = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()

        var bestMatch: SpatialAddonTrackMatch? = null

        try {
            httpClient.newCall(searchReq).execute().use { response ->
                if (response.code == 429) {
                    rateLimitCooldowns[baseUrl] = System.currentTimeMillis() + 60_000L // 1 minute quiet
                    Log.w(TAG, "Addon [${addon.name}] 429 rate limited. Backing off for 60s.")
                    return@withContext null
                }
                if (!response.isSuccessful) return@withContext null

                val body = response.body.string()
                val json = JSONObject(body)
                val tracks = json.optJSONArray("tracks") ?: return@withContext null

                var minDurationDiff = Int.MAX_VALUE
                for (i in 0 until tracks.length()) {
                    val trackObj = tracks.optJSONObject(i) ?: continue
                    val id = trackObj.optString("id").ifBlank { trackObj.optString("trackId") }
                    if (id.isBlank()) continue

                    val trackDuration = trackObj.optDouble("duration", 0.0).toInt()
                    val directUrl = trackObj.optString("streamURL").ifBlank { trackObj.optString("url") }.takeIf { it.isNotBlank() }

                    val diff = if (targetSec > 0 && trackDuration > 0) {
                        abs(trackDuration - targetSec)
                    } else 0

                    // Accept if duration difference is within 4 seconds, or if target is unknown
                    if (targetSec <= 0 || diff <= 4) {
                        if (diff < minDurationDiff) {
                            minDurationDiff = diff
                            bestMatch = SpatialAddonTrackMatch(
                                trackId = id,
                                title = trackObj.optString("title"),
                                artist = trackObj.optString("artist"),
                                durationSeconds = trackDuration,
                                directStreamUrl = directUrl,
                                formatTag = trackObj.optString("format", "FLAC"),
                                bitDepth = trackObj.optInt("bitDepth", 16),
                                sampleRateHz = trackObj.optInt("sampleRate", 44100)
                            )
                            if (diff == 0) break // Exact duration match
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Addon [${addon.name}] search failed for '$query': ${e.message}")
            return@withContext null
        }

        val match = bestMatch ?: return@withContext null

        // ── Fast-path short-circuit: direct streamURL on search row ──
        if (!match.directStreamUrl.isNullOrBlank()) {
            ConsoleLogger.stream("⚡ Fast-path direct stream acquired from [${addon.name}]")
            return@withContext SpatialAddonStreamResult(
                streamUrl = match.directStreamUrl,
                formatTag = "${addon.name} • ${match.formatTag.uppercase(Locale.ROOT)}",
                sampleRateHz = match.sampleRateHz,
                bitDepth = match.bitDepth,
                isAtmos = match.formatTag.contains("atmos", ignoreCase = true),
                isDash = match.directStreamUrl.contains(".mpd") || match.formatTag.contains("dash", ignoreCase = true),
                isHls = match.directStreamUrl.contains(".m3u8") || match.formatTag.contains("hls", ignoreCase = true)
            )
        }

        // ── Standard path: fetch /stream/{id} ──
        val encodedTrackId = URLEncoder.encode(match.trackId, StandardCharsets.UTF_8.toString())
        val streamEndpointUrl = "$baseUrl/stream/$encodedTrackId$qualityParam"
        val streamReq = Request.Builder()
            .url(streamEndpointUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            httpClient.newCall(streamReq).execute().use { response ->
                if (response.code == 429) {
                    rateLimitCooldowns[baseUrl] = System.currentTimeMillis() + 60_000L
                    return@withContext null
                }
                if (!response.isSuccessful) return@withContext null

                val body = response.body.string()
                val json = JSONObject(body)
                val streamUrl = json.optString("url").trim()
                if (streamUrl.isBlank()) return@withContext null

                val formatStr = json.optString("format", match.formatTag)
                val sampleRate = json.optInt("sampleRate", match.sampleRateHz)
                val bitDepth = json.optInt("bitDepth", match.bitDepth)
                val isAtmos = json.optString("audioMode").contains("atmos", ignoreCase = true) ||
                    json.optString("quality").contains("atmos", ignoreCase = true)

                val manifestType = json.optString("manifest", "").lowercase(Locale.ROOT)
                val isDash = manifestType == "dash" || formatStr.equals("dash", ignoreCase = true) || streamUrl.contains(".mpd")
                val isHls = manifestType == "hls" || formatStr.equals("hls", ignoreCase = true) || streamUrl.contains(".m3u8")

                val customHeaders = mutableMapOf<String, String>()
                val headersObj = json.optJSONObject("headers")
                if (headersObj != null) {
                    for (k in headersObj.keys()) {
                        customHeaders[k] = headersObj.optString(k)
                    }
                }

                val rateDisplay = if (sampleRate > 1000) "${sampleRate / 1000}kHz" else "$sampleRate"
                val tag = "${addon.name} • $bitDepth-bit / $rateDisplay ${formatStr.uppercase(Locale.ROOT)}"

                ConsoleLogger.stream("⚡ Stream resolved via [${addon.name}]: $tag")
                return@withContext SpatialAddonStreamResult(
                    streamUrl = streamUrl,
                    formatTag = tag,
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                    isAtmos = isAtmos,
                    isDash = isDash,
                    isHls = isHls,
                    customHeaders = customHeaders
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Addon [${addon.name}] stream resolution failed for track ${match.trackId}: ${e.message}")
            null
        }
    }
}

