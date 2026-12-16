package com.codetrio.spatialflow.data.sourcepool.adaptive

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Universal lossless stream scraper and audio fidelity extractor.
 *
 * Dynamically parses arbitrary endpoint response payloads (JSON schemas,
 * nested objects, or web player HTML / manifest tags) to extract direct lossless
 * streams (FLAC, ALAC, WAV, M4A) without relying on rigid, hardcoded keys.
 */
object AdaptiveStreamScraper {

    private const val TAG = "AdaptiveStreamScraper"

    data class ExtractedAudioStream(
        val url: String,
        val bitDepth: Int = 16,
        val sampleRateHz: Int = 44100,
        val codec: String = "flac",
        val isLossless: Boolean = true
    )

    private val httpClient: OkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(2000, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private val AUDIO_URL_REGEX = Pattern.compile(
        """https?://[^\s"'<>\\]+?\.(flac|alac|wav|m4a|mp4)(?:\?[^\s"'<>\\]*)?""",
        Pattern.CASE_INSENSITIVE
    )

    private val HTML_MEDIA_TAG_REGEX = Pattern.compile(
        """<(?:audio|source)[^>]+?src=["'](https?://[^"']+)["']""",
        Pattern.CASE_INSENSITIVE
    )

    private val NEXT_DATA_REGEX = Pattern.compile(
        """<script\s+id="__NEXT_DATA__"[^>]*>(\{.*?\})</script>""",
        Pattern.DOTALL or Pattern.CASE_INSENSITIVE
    )

    /**
     * Extracts an audio stream from an arbitrary body string (JSON or HTML).
     */
    fun extractStreamFromBody(body: String, targetQuality: String = "LOSSLESS"): ExtractedAudioStream? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null

        // 1. Attempt JSON parsing
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val jsonStream = extractFromJson(trimmed, targetQuality)
            if (jsonStream != null) return jsonStream
        }

        // 2. Attempt HTML parsing / scraping
        if (trimmed.contains("<html") || trimmed.contains("<audio") || trimmed.contains("<script")) {
            val htmlStream = extractFromHtml(trimmed, targetQuality)
            if (htmlStream != null) return htmlStream
        }

        // 3. Fallback: regex search for raw FLAC / audio stream URLs in response
        val matcher = AUDIO_URL_REGEX.matcher(trimmed)
        if (matcher.find()) {
            val candidateUrl = matcher.group(0).orEmpty()
            if (isValidCandidateUrl(candidateUrl)) {
                val isFlac = candidateUrl.contains(".flac", ignoreCase = true)
                val bitDepth = if (targetQuality.startsWith("HI_RES")) 24 else 16
                val sampleRate = if (targetQuality.startsWith("HI_RES")) 96000 else 44100
                return ExtractedAudioStream(
                    url = candidateUrl,
                    bitDepth = bitDepth,
                    sampleRateHz = sampleRate,
                    codec = if (isFlac) "flac" else "m4a",
                    isLossless = isFlac
                )
            }
        }

        return null
    }

    private fun extractFromJson(jsonStr: String, targetQuality: String): ExtractedAudioStream? {
        return try {
            if (jsonStr.startsWith("[")) {
                val array = JSONArray(jsonStr)
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val res = deepSearchJsonObject(item, targetQuality)
                    if (res != null) return res
                }
                null
            } else {
                val root = JSONObject(jsonStr)
                deepSearchJsonObject(root, targetQuality)
            }
        } catch (e: Exception) {
            Log.d(TAG, "JSON extraction error: ${e.message}")
            null
        }
    }

    private fun deepSearchJsonObject(obj: JSONObject, targetQuality: String, depth: Int = 0): ExtractedAudioStream? {
        if (depth > 6) return null

        // Check common direct keys: url, streamUrl, downloadUrl, mediaUrl, lossless, m4a, src
        val candidateKeys = listOf("url", "streamUrl", "lossless", "downloadUrl", "stream_url", "mediaUrl", "audioUrl", "src")
        for (key in candidateKeys) {
            val str = obj.optString(key).trim()
            if (isValidCandidateUrl(str)) {
                val bitDepth = obj.optInt("bitDepth", obj.optInt("bit_depth", if (targetQuality.startsWith("HI_RES")) 24 else 16))
                val sampleRate = obj.optInt("sampleRate", obj.optInt("sample_rate", if (targetQuality.startsWith("HI_RES")) 96000 else 44100))
                val codec = obj.optString("codec", obj.optString("format", "flac")).lowercase(Locale.ROOT)
                val isLossless = codec.contains("flac") || codec.contains("alac") || bitDepth > 16 || sampleRate > 44100
                return ExtractedAudioStream(
                    url = str,
                    bitDepth = bitDepth,
                    sampleRateHz = sampleRate,
                    codec = codec,
                    isLossless = isLossless
                )
            }
        }

        // Recurse into nested objects
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val childObj = obj.optJSONObject(k)
            if (childObj != null) {
                val res = deepSearchJsonObject(childObj, targetQuality, depth + 1)
                if (res != null) return res
            }
            val childArr = obj.optJSONArray(k)
            if (childArr != null) {
                for (i in 0 until childArr.length()) {
                    val arrObj = childArr.optJSONObject(i) ?: continue
                    val res = deepSearchJsonObject(arrObj, targetQuality, depth + 1)
                    if (res != null) return res
                }
            }
        }

        return null
    }

    private fun extractFromHtml(html: String, targetQuality: String): ExtractedAudioStream? {
        // Check Next.js embedded data state
        val nextMatcher = NEXT_DATA_REGEX.matcher(html)
        if (nextMatcher.find()) {
            val nextJson = nextMatcher.group(1)
            if (!nextJson.isNullOrBlank()) {
                val stream = extractFromJson(nextJson, targetQuality)
                if (stream != null) return stream
            }
        }

        // Check HTML audio or source tags
        val tagMatcher = HTML_MEDIA_TAG_REGEX.matcher(html)
        while (tagMatcher.find()) {
            val mediaUrl = tagMatcher.group(1).orEmpty()
            if (isValidCandidateUrl(mediaUrl)) {
                return ExtractedAudioStream(
                    url = mediaUrl,
                    bitDepth = if (targetQuality.startsWith("HI_RES")) 24 else 16,
                    sampleRateHz = if (targetQuality.startsWith("HI_RES")) 96000 else 44100,
                    codec = if (mediaUrl.contains(".flac", ignoreCase = true)) "flac" else "aac",
                    isLossless = mediaUrl.contains(".flac", ignoreCase = true)
                )
            }
        }

        return null
    }

    private fun isValidCandidateUrl(url: String): Boolean {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        // Exclude image, css, js, and preview snippets
        val lower = url.lowercase(Locale.ROOT)
        if (lower.contains(".jpg") || lower.contains(".jpeg") || lower.contains(".png") ||
            lower.contains(".webp") || lower.contains(".js") || lower.contains(".css") ||
            lower.contains("range=20-30")) {
            return false
        }
        return true
    }

    /**
     * Rapid Range probe (0-100 bytes) checking for true FLAC container magic bytes ("fLaC").
     */
    fun probeStreamFidelity(streamUrl: String): Pair<Int, Int>? {
        return try {
            val req = Request.Builder()
                .url(streamUrl)
                .header("Range", "bytes=0-100")
                .header("User-Agent", "SpatialFlow/AdaptiveScraper")
                .get()
                .build()

            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) return null
                val bytes = response.body.bytes()
                if (bytes.size >= 4) {
                    // FLAC magic bytes: 0x66 0x4C 0x61 0x43 ("fLaC")
                    val isFlac = bytes[0] == 0x66.toByte() && bytes[1] == 0x4C.toByte() &&
                            bytes[2] == 0x61.toByte() && bytes[3] == 0x43.toByte()
                    if (isFlac && bytes.size >= 26) {
                        // STREAMINFO block parse: sample rate & bit depth
                        val sampleRate = ((bytes[18].toInt() and 0xFF) shl 12) or
                                ((bytes[19].toInt() and 0xFF) shl 4) or
                                ((bytes[20].toInt() and 0xF0) ushr 4)
                        val bitDepth = (((bytes[20].toInt() and 0x0E) ushr 1) + 1)
                        if (sampleRate in 8000..384000 && bitDepth in 8..32) {
                            return Pair(bitDepth, sampleRate)
                        }
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
