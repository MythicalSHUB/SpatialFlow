package com.codetrio.spatialflow.data.lyrics.providers

import android.util.Log
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.PaxsenixLyrics
import com.codetrio.spatialflow.data.lyrics.TrackMetadata
import com.codetrio.spatialflow.data.muzo.MuzoAccountManager
import com.codetrio.spatialflow.data.muzo.MuzoApiClient
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Muzo / Kouzu Lyrics Provider.
 *
 * Supports:
 * - Official Muzo Data API (https://data.kouzu.in/api/v1/lyrics) with full syllable-level karaoke timing
 * - Legacy Muzo/MLS fallback endpoints
 * - Direct YouTube videoId and catalog search
 */
class KouzuLyricsProvider : LyricsProvider {

    companion object {
        private const val TAG = "KouzuLyricsProvider"
        private val LEGACY_BASE_URL: String
            get() = com.codetrio.spatialflow.BuildConfig.MUZO_API_URL.trim().trimEnd('/').let { if (it.isNotBlank()) "$it/api" else "" }

        private val client = com.codetrio.spatialflow.data.network.NetworkHub.newApiBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    override fun getName(): String = "Muzo"
    override fun getPriority(): Int = 4 // Word-by-word karaoke provider

    override fun search(track: TrackMetadata): LyricsResult? {
        val videoId = track.videoId?.trim()?.takeIf { it.isNotBlank() }

        // 1. First priority: Official Muzo Data API (syllable & word-synced)
        // ONLY executed if user has an active key AND explicitly opted in to use quota for lyrics
        if (videoId != null && MuzoAccountManager.hasKey() && MuzoAccountManager.isLyricsQuotaEnabled()) {
            val officialResult = fetchFromOfficialMuzoApi(
                videoId = videoId,
                title = track.cleanedTitle,
                artist = track.cleanedArtist,
                durationSeconds = (track.durationMs / 1000L).takeIf { it > 0L }
            )
            if (officialResult != null) return officialResult
        }

        // 2. Legacy direct lookup
        if (LEGACY_BASE_URL.isNotBlank() && videoId != null) {
            val result = fetchLegacyByVideoId(videoId, track.cleanedTitle, track.cleanedArtist)
            if (result != null) return result
        }

        val title = track.cleanedTitle
        val artist = track.cleanedArtist
        if (title.isBlank() || artist.isBlank()) return null

        // 3. Fallback search endpoint
        if (LEGACY_BASE_URL.isNotBlank()) {
            try {
                val query = URLEncoder.encode("$title $artist", "UTF-8")
                val req = Request.Builder()
                    .url("$LEGACY_BASE_URL/search?q=$query&limit=3")
                    .header("Accept", "application/json")
                    .header("User-Agent", "SpatialFlow/1.0.0")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body.string()
                        if (body.isNotBlank()) {
                            val items = JsonParser.parseString(body).asJsonArray
                            for (itemElem in items) {
                                val item = itemElem.asJsonObject
                                val foundId = item.get("id")?.asString
                                if (!foundId.isNullOrBlank()) {
                                    val result = fetchLegacyByVideoId(foundId, title, artist)
                                    if (result != null) return result
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Search failed on Kouzu for '$title $artist': ${e.message}")
            }
        }

        return null
    }

    /**
     * Resolves syllable-level synchronized lyrics via [MuzoApiClient] (uses configured MUZO_DATA_API_URL + 429 backoff).
     */
    private fun fetchFromOfficialMuzoApi(
        videoId: String,
        title: String,
        artist: String,
        durationSeconds: Long? = null
    ): LyricsResult? {
        if (!MuzoApiClient.isConfigured()) return null
        return try {
            val resp = runBlocking {
                MuzoApiClient.resolveLyrics(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    durationSeconds = durationSeconds
                )
            } ?: return null

            val sb = StringBuilder()
            resp.lines.forEach { line ->
                sb.append(formatLrcTimestamp(line.atMs, bracketed = true))
                if (line.syllables.isNotEmpty()) {
                    line.syllables.forEachIndexed { idx, syl ->
                        sb.append(formatLrcTimestamp(syl.atMs, bracketed = false)).append(syl.text)
                        if (idx < line.syllables.size - 1 && !syl.text.endsWith(" ")) {
                            sb.append(" ")
                        }
                    }
                } else {
                    sb.append(line.text)
                }
                sb.append("\n")
            }

            val lrcString = sb.toString().trim()
            val plainText = resp.plain?.takeIf { it.isNotBlank() }
            if (lrcString.isNotBlank()) {
                LyricsResult(
                    providerName = getName(),
                    matchedTitle = resp.name ?: title,
                    matchedArtist = resp.artist ?: artist
                ).apply {
                    setSyncedLyrics(lrcString)
                    setWordByWord(resp.hasWordSync)
                    if (!plainText.isNullOrBlank()) setPlainLyrics(plainText)
                    Log.d(TAG, "Official Muzo syllable lyrics acquired for $videoId ($title)")
                }
            } else if (!plainText.isNullOrBlank()) {
                LyricsResult(
                    providerName = getName(),
                    matchedTitle = resp.name ?: title,
                    matchedArtist = resp.artist ?: artist
                ).apply { setPlainLyrics(plainText) }
            } else null
        } catch (e: Exception) {
            Log.d(TAG, "Official Muzo lyrics lookup bypassed for $videoId: ${e.message}")
            null
        }
    }

    private fun fetchLegacyByVideoId(videoId: String, title: String, artist: String): LyricsResult? {
        try {
            val req = Request.Builder()
                .url("$LEGACY_BASE_URL/lyrics/$videoId")
                .header("Accept", "application/json")
                .header("User-Agent", "SpatialFlow/1.0.0")
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body.string()
                    if (body.isNotBlank()) {
                        val lrc = parseLegacyKouzuLyricsResponse(body)
                        if (!lrc.isNullOrBlank()) {
                            val result = LyricsResult(
                                providerName = getName(),
                                matchedTitle = title,
                                matchedArtist = artist
                            )
                            result.setSyncedLyrics(lrc)
                            if (PaxsenixLyrics.isWordByWord(lrc) || lrc.contains("<")) {
                                result.setWordByWord(true)
                            }
                            Log.d(TAG, "Successfully fetched legacy Kouzu lyrics for videoId=$videoId ($title - $artist)")
                            return result
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch legacy Kouzu lyrics for $videoId: ${e.message}")
        }
        return null
    }

    private fun parseLegacyKouzuLyricsResponse(jsonStr: String): String? {
        return runCatching {
            val root = JsonParser.parseString(jsonStr).asJsonObject
            val lyricsArr = root.getAsJsonArray("lyrics") ?: return null
            if (lyricsArr.size() == 0) return null

            val isWordType = root.get("type")?.asString?.equals("Word", ignoreCase = true) == true
            val sb = StringBuilder()

            for (i in 0 until lyricsArr.size()) {
                val lineObj = lyricsArr.get(i).asJsonObject
                val timeMs = lineObj.get("time")?.asLong ?: continue
                val timeTag = formatLrcTimestamp(timeMs, bracketed = true)
                sb.append(timeTag)

                val syllables = lineObj.getAsJsonArray("syllabus")
                if (isWordType && syllables != null && syllables.size() > 0) {
                    for (j in 0 until syllables.size()) {
                        val sylObj = syllables.get(j).asJsonObject
                        val sylText = sylObj.get("text")?.asString ?: ""
                        val sylTimeMs = sylObj.get("time")?.asLong ?: 0L
                        val sylTag = formatLrcTimestamp(sylTimeMs, bracketed = false)
                        sb.append(sylTag).append(sylText)
                    }
                } else {
                    val text = lineObj.get("text")?.asString ?: ""
                    sb.append(text)
                }
                sb.append("\n")
            }

            sb.toString().trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun formatLrcTimestamp(timeMs: Long, bracketed: Boolean): String {
        val safeTime = timeMs.coerceAtLeast(0L)
        val minutes = safeTime / 60000L
        val seconds = (safeTime % 60000L) / 1000L
        val hundredths = (safeTime % 1000L) / 10L
        val formatted = String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, hundredths)
        return if (bracketed) "[$formatted]" else "<$formatted>"
    }
}
