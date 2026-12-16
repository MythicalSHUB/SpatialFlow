package com.codetrio.spatialflow.data.lyrics.providers

import android.util.Log
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.TrackMetadata
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.bestMatch
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.hasLyrics
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.toEnhancedLrc
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient

/**
 * NetEase Cloud Music direct provider (supports word-by-word YRC & line-synced LRC).
 */
class NetEaseProvider(
    private val client: OkHttpClient,
    private val gson: Gson = Gson()
) : LyricsProvider {

    companion object {
        private const val TAG = "NetEaseProvider"
        private const val SEARCH_LIMIT = "10"
        private val YRC_LINE_REGEX = Regex("""^\[(\d+),\d+](.*)$""")
        private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+),-?\d+\)(.*?)(?=\(\d+,\d+,-?\d+\)|$)""")
    }

    private data class SearchResponse(@SerializedName("result") val result: SearchResult? = null)
    private data class SearchResult(@SerializedName("songs") val songs: List<Song> = emptyList())
    private data class Song(
        @SerializedName("id") val id: Long = 0L,
        @SerializedName("name") val name: String = "",
        @SerializedName("duration") val duration: Long = 0L,
        @SerializedName("artists") val artists: List<Artist> = emptyList(),
        @SerializedName("alias") val alias: List<String> = emptyList()
    )
    private data class Artist(@SerializedName("name") val name: String = "")
    private data class LyricResponse(
        @SerializedName("lrc") val lrc: LyricBody? = null,
        @SerializedName("yrc") val yrc: LyricBody? = null
    )
    private data class LyricBody(@SerializedName("lyric") val lyric: String? = null)

    override fun getName(): String = "NetEase"

    override fun getPriority(): Int = 8

    override fun search(track: TrackMetadata): LyricsResult? {
        return try {
            val title = track.cleanedTitle.ifBlank { track.rawTitle }
            val artist = track.cleanedArtist.ifBlank { track.rawArtist }
            val durationSec = (track.durationMs / 1000L).toInt()

            val searchJson = DirectLyricsHelper.httpGet(
                client,
                "https://music.163.com/api/search/get",
                mapOf("s" to "$title $artist".trim(), "type" to "1", "limit" to SEARCH_LIMIT)
            ) ?: return null
            val songs = gson.fromJson(searchJson, SearchResponse::class.java)?.result?.songs.orEmpty()
            val matched = songs.map { song ->
                DirectTrackCandidate(
                    titles = listOf(song.name) + song.alias,
                    artists = song.artists.map { it.name },
                    durationSec = (song.duration / 1000L).toInt(),
                    ref = song
                )
            }.bestMatch(title, artist, durationSec) ?: return null

            val lyricJson = DirectLyricsHelper.httpGet(
                client,
                "https://music.163.com/api/song/lyric",
                mapOf("id" to matched.id.toString(), "lv" to "1", "yv" to "1")
            ) ?: return null
            val lyricResp = gson.fromJson(lyricJson, LyricResponse::class.java) ?: return null

            val yrcLines = lyricResp.yrc?.lyric?.let(::parseYrc)?.takeIf { it.isNotEmpty() }
            val lrcLines = yrcLines ?: lyricResp.lrc?.lyric?.let(DirectLyricsHelper::parseLrc).orEmpty()
            val cleaned = with(DirectLyricsHelper) { lrcLines.withoutCredits() }
            if (!with(DirectLyricsHelper) { cleaned.hasLyrics() }) return null

            val isWordByWord = cleaned.any { it.words.isNotEmpty() }
            LyricsResult(
                providerName = getName(),
                confidence = if (isWordByWord) 0.90f else 0.84f,
                isWordByWord = isWordByWord,
                matchedTitle = matched.name,
                matchedArtist = matched.artists.firstOrNull()?.name,
                matchedDuration = (matched.duration / 1000f)
            ).setSyncedLyrics(cleaned.toEnhancedLrc())
        } catch (e: Exception) {
            Log.w(TAG, "NetEase search failed: ${e.message}")
            null
        }
    }

    private fun parseYrc(yrc: String): List<DirectTimedLine> = yrc.lineSequence().mapNotNull { raw ->
        val line = YRC_LINE_REGEX.matchEntire(raw.trim()) ?: return@mapNotNull null
        val words = YRC_WORD_REGEX.findAll(line.groupValues[2]).map { word ->
            val start = word.groupValues[1].toLong()
            DirectTimedWord(word.groupValues[3], start, start + word.groupValues[2].toLong())
        }.toList()
        DirectTimedLine(line.groupValues[1].toLong(), words.joinToString("") { it.text }.trim(), words)
    }.toList()
}
