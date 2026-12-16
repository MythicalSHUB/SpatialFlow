package com.codetrio.spatialflow.data.lyrics.providers

import android.util.Base64
import android.util.Log
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.TrackMetadata
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.bestMatch
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.toEnhancedLrc
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient

/**
 * QQ Music direct lyrics provider (line-synced LRC with credit stripping).
 */
class QQMusicProvider(
    private val client: OkHttpClient,
    private val gson: Gson = Gson()
) : LyricsProvider {

    companion object {
        private const val TAG = "QQMusicProvider"
        private const val SEARCH_LIMIT = 10
        private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
    }

    private data class SearchResponse(@SerializedName("req") val req: SearchReq? = null)
    private data class SearchReq(@SerializedName("data") val data: SearchData? = null)
    private data class SearchData(@SerializedName("body") val body: SearchBody? = null)
    private data class SearchBody(@SerializedName("song") val song: SongList? = null)
    private data class SongList(@SerializedName("list") val list: List<Song> = emptyList())
    private data class Song(
        @SerializedName("id") val id: Long = 0L,
        @SerializedName("mid") val mid: String = "",
        @SerializedName("name") val name: String = "",
        @SerializedName("interval") val interval: Int = 0,
        @SerializedName("singer") val singer: List<Singer> = emptyList()
    )
    private data class Singer(@SerializedName("name") val name: String = "")

    private data class LyricResponse(@SerializedName("req") val req: LyricReq? = null)
    private data class LyricReq(@SerializedName("data") val data: LyricData? = null)
    private data class LyricData(@SerializedName("lyric") val lyric: String? = null)

    override fun getName(): String = "QQMusic"

    override fun getPriority(): Int = 14

    override fun search(track: TrackMetadata): LyricsResult? {
        return try {
            val title = track.cleanedTitle.ifBlank { track.rawTitle }
            val artist = track.cleanedArtist.ifBlank { track.rawArtist }
            val durationSec = (track.durationMs / 1000L).toInt()

            val searchParam = JsonObject().apply {
                addProperty("query", "$title $artist".trim())
                addProperty("num_per_page", SEARCH_LIMIT)
                addProperty("page_num", 1)
                addProperty("search_type", 0)
            }
            val searchJson = musicu("music.search.SearchCgiService", "DoSearchForQQMusicDesktop", searchParam)
                ?: return null
            val songs = gson.fromJson(searchJson, SearchResponse::class.java)
                ?.req?.data?.body?.song?.list.orEmpty()
            val matched = songs.map { song ->
                DirectTrackCandidate(
                    titles = listOf(song.name),
                    artists = song.singer.map { it.name },
                    durationSec = song.interval,
                    ref = song
                )
            }.bestMatch(title, artist, durationSec) ?: return null

            val lyricParam = JsonObject().apply {
                addProperty("songMID", matched.mid)
                addProperty("songID", matched.id)
            }
            val lyricJson = musicu("music.musichallSong.PlayLyricInfo", "GetPlayLyricInfo", lyricParam)
                ?: return null
            val encoded = gson.fromJson(lyricJson, LyricResponse::class.java)
                ?.req?.data?.lyric.orEmpty()
            if (encoded.isBlank()) return null

            val lrc = String(Base64.decode(encoded, Base64.DEFAULT))
            val cleaned = with(DirectLyricsHelper) { DirectLyricsHelper.parseLrc(lrc).withoutCredits() }
            if (!with(DirectLyricsHelper) { cleaned.hasLyrics() }) return null

            LyricsResult(
                providerName = getName(),
                confidence = 0.82f,
                isWordByWord = false,
                matchedTitle = matched.name,
                matchedArtist = matched.singer.firstOrNull()?.name,
                matchedDuration = matched.interval.toFloat()
            ).setSyncedLyrics(cleaned.toEnhancedLrc())
        } catch (e: Exception) {
            Log.w(TAG, "QQMusic search failed: ${e.message}")
            null
        }
    }

    private fun musicu(module: String, method: String, param: JsonObject): String? {
        val reqObj = JsonObject().apply {
            addProperty("module", module)
            addProperty("method", method)
            add("param", param)
        }
        val body = JsonObject().apply { add("req", reqObj) }.toString()
        return DirectLyricsHelper.httpPostJson(client, MUSICU_URL, body)
    }
}
