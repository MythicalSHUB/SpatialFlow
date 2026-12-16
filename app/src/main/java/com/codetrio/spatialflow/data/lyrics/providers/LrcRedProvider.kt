package com.codetrio.spatialflow.data.lyrics.providers

import android.util.Log
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.TrackMetadata
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.bestMatch
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import kotlin.math.roundToInt

/**
 * LrcRed provider: fetches Apple-style TTML (word/syllable timing, singers, background vocals).
 */
class LrcRedProvider(
    private val client: OkHttpClient,
    private val gson: Gson = Gson()
) : LyricsProvider {

    companion object {
        private const val TAG = "LrcRedProvider"
        private const val BASE_URL = "https://lrc.red"
    }

    private data class SearchResponse(
        @SerializedName("hits") val hits: List<Hit> = emptyList()
    )

    private data class Hit(
        @SerializedName("isrc") val isrc: String = "",
        @SerializedName("title") val title: String = "",
        @SerializedName("artist") val artist: String = "",
        @SerializedName("duration") val duration: Double = 0.0
    )

    override fun getName(): String = "LrcRed"

    override fun getPriority(): Int = 4

    override fun search(track: TrackMetadata): LyricsResult? {
        return try {
            val title = track.cleanedTitle.ifBlank { track.rawTitle }
            val artist = track.cleanedArtist.ifBlank { track.rawArtist }
            val durationSec = (track.durationMs / 1000L).toInt()

            val hit = findMatch("$title $artist", title, artist, durationSec)
                ?: findMatch(title, title, artist, durationSec)
                ?: return null

            val ttml = DirectLyricsHelper.httpGet(client, "$BASE_URL/s/${hit.isrc}.ttml")
                ?.takeIf { it.isNotBlank() && (it.contains("<tt") || it.contains("<p ")) }
                ?: return null

            LyricsResult(
                providerName = getName(),
                confidence = 0.92f,
                isWordByWord = true,
                matchedTitle = hit.title,
                matchedArtist = hit.artist,
                matchedDuration = hit.duration.toFloat()
            ).setSyncedLyrics(ttml)
        } catch (e: Exception) {
            Log.w(TAG, "LrcRed search failed: ${e.message}")
            null
        }
    }

    private fun findMatch(query: String, title: String, artist: String, durationSec: Int): Hit? {
        if (query.isBlank()) return null
        val json = DirectLyricsHelper.httpGet(client, "$BASE_URL/search.json", mapOf("q" to query))
            ?: return null
        val resp = gson.fromJson(json, SearchResponse::class.java) ?: return null
        val candidates = resp.hits.filter { it.isrc.isNotBlank() }.map { hit ->
            DirectTrackCandidate(
                titles = listOf(hit.title),
                artists = listOf(hit.artist),
                durationSec = hit.duration.roundToInt(),
                ref = hit
            )
        }
        return candidates.bestMatch(title, artist, durationSec)
    }
}
