package com.codetrio.spatialflow.data.lyrics.providers

import android.util.Base64
import android.util.Log
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.TrackMetadata
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.bestMatch
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.hasLyrics
import com.codetrio.spatialflow.data.lyrics.providers.DirectLyricsHelper.toEnhancedLrc
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient

/**
 * Deezer direct lyrics provider (anonymous JWT login + GraphQL word-by-word & line-synced lyrics).
 */
class DeezerProvider(
    private val client: OkHttpClient,
    private val gson: Gson = Gson()
) : LyricsProvider {

    companion object {
        private const val TAG = "DeezerProvider"
        private const val SEARCH_LIMIT = "10"
        private const val FALLBACK_TOKEN_LIFETIME_MS = 5 * 60_000L
        private const val TOKEN_RENEW_MARGIN_MS = 30_000L
        private const val NO_SPACE_BEFORE = ",.!?;:)]}…"
        private val UNSPACED_SCRIPTS = setOf(
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.THAI,
            Character.UnicodeScript.LAO,
            Character.UnicodeScript.KHMER,
            Character.UnicodeScript.MYANMAR
        )
    }

    @Volatile
    private var cachedToken: String? = null
    @Volatile
    private var tokenExpiresAtMs = 0L
    private val tokenLock = Any()

    private data class AuthResponse(@SerializedName("jwt") val jwt: String = "")
    private data class SearchResponse(@SerializedName("data") val data: List<Track> = emptyList())
    private data class Track(
        @SerializedName("id") val id: Long = 0L,
        @SerializedName("title") val title: String = "",
        @SerializedName("title_short") val titleShort: String = "",
        @SerializedName("duration") val duration: Int = 0,
        @SerializedName("artist") val artist: Artist? = null
    )
    private data class Artist(@SerializedName("name") val name: String = "")

    private data class LyricsResponse(@SerializedName("data") val data: Data? = null)
    private data class Data(@SerializedName("track") val track: LyricsTrack? = null)
    private data class LyricsTrack(@SerializedName("lyrics") val lyrics: LyricsBody? = null)
    private data class LyricsBody(
        @SerializedName("text") val text: String? = null,
        @SerializedName("synchronizedLines") val synchronizedLines: List<SyncLine>? = null,
        @SerializedName("synchronizedWordByWordLines") val synchronizedWordByWordLines: List<WordLine>? = null
    )
    private data class SyncLine(
        @SerializedName("milliseconds") val milliseconds: Long = 0L,
        @SerializedName("line") val line: String = ""
    )
    private data class WordLine(
        @SerializedName("start") val start: Long = 0L,
        @SerializedName("words") val words: List<WordToken> = emptyList()
    )
    private data class WordToken(
        @SerializedName("start") val start: Long = 0L,
        @SerializedName("end") val end: Long = 0L,
        @SerializedName("word") val word: String = ""
    )

    override fun getName(): String = "Deezer"

    override fun getPriority(): Int = 6

    override fun search(track: TrackMetadata): LyricsResult? {
        return try {
            val title = track.cleanedTitle.ifBlank { track.rawTitle }
            val artist = track.cleanedArtist.ifBlank { track.rawArtist }
            val durationSec = (track.durationMs / 1000L).toInt()

            val searchJson = DirectLyricsHelper.httpGet(
                client,
                "https://api.deezer.com/search",
                mapOf("q" to "$title $artist".trim(), "limit" to SEARCH_LIMIT)
            ) ?: return null
            val searchResp = gson.fromJson(searchJson, SearchResponse::class.java) ?: return null
            val matched = searchResp.data.map {
                DirectTrackCandidate(
                    titles = listOf(it.title, it.titleShort),
                    artists = listOfNotNull(it.artist?.name),
                    durationSec = it.duration,
                    ref = it
                )
            }.bestMatch(title, artist, durationSec) ?: return null

            val lyrics = fetchLyrics(matched.id) ?: return null
            val wordLines = lyrics.synchronizedWordByWordLines.orEmpty()
            val timedLines = if (wordLines.isNotEmpty()) {
                wordLines.map { line ->
                    val words = mutableListOf<DirectTimedWord>()
                    line.words.forEach { w ->
                        val trimmed = w.word.trim()
                        if (trimmed.isNotEmpty()) {
                            val needsSpace = words.isNotEmpty() && !isAttached(words.last().text, trimmed)
                            words.add(
                                DirectTimedWord(
                                    text = if (needsSpace) " $trimmed" else trimmed,
                                    startMs = w.start,
                                    endMs = w.end
                                )
                            )
                        }
                    }
                    DirectTimedLine(
                        startMs = line.start,
                        text = joinWords(line.words.map { it.word }),
                        words = words
                    )
                }
            } else {
                lyrics.synchronizedLines.orEmpty().map { DirectTimedLine(it.milliseconds, it.line.trim()) }
            }

            if (timedLines.hasLyrics()) {
                val isWordByWord = timedLines.any { it.words.isNotEmpty() }
                LyricsResult(
                    providerName = getName(),
                    confidence = if (isWordByWord) 0.90f else 0.85f,
                    isWordByWord = isWordByWord,
                    matchedTitle = matched.title,
                    matchedArtist = matched.artist?.name,
                    matchedDuration = matched.duration.toFloat()
                ).setSyncedLyrics(timedLines.toEnhancedLrc())
            } else if (!lyrics.text.isNullOrBlank()) {
                LyricsResult(
                    providerName = getName(),
                    confidence = 0.72f,
                    isWordByWord = false,
                    matchedTitle = matched.title,
                    matchedArtist = matched.artist?.name,
                    matchedDuration = matched.duration.toFloat()
                ).setPlainLyrics(lyrics.text.replace("\r\n", "\n").trim())
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "Deezer search failed: ${e.message}")
            null
        }
    }

    private fun fetchLyrics(trackId: Long): LyricsBody? {
        val query = "query { track(trackId: \"$trackId\") { lyrics { text " +
            "synchronizedLines { milliseconds line } " +
            "synchronizedWordByWordLines { start words { start end word } } } } }"
        val payload = JsonObject().apply { addProperty("query", query) }.toString()
        val raw = try {
            DirectLyricsHelper.httpPostJson(client, "https://pipe.deezer.com/api", payload, accessToken())
        } catch (e: Exception) {
            synchronized(tokenLock) { cachedToken = null }
            throw e
        } ?: run {
            synchronized(tokenLock) { cachedToken = null }
            return null
        }
        return gson.fromJson(raw, LyricsResponse::class.java)?.data?.track?.lyrics
    }

    private fun accessToken(): String {
        synchronized(tokenLock) {
            cachedToken?.takeIf { System.currentTimeMillis() < tokenExpiresAtMs }?.let { return it }
            val raw = DirectLyricsHelper.httpGet(
                client,
                "https://auth.deezer.com/login/anonymous",
                mapOf("jo" to "p", "rto" to "c")
            ) ?: throw IllegalStateException("Deezer anonymous auth failed")
            val jwt = gson.fromJson(raw, AuthResponse::class.java)?.jwt.orEmpty()
            require(jwt.isNotBlank()) { "Empty Deezer JWT" }
            val expMs = expiryOf(jwt) ?: (System.currentTimeMillis() + FALLBACK_TOKEN_LIFETIME_MS)
            cachedToken = jwt
            tokenExpiresAtMs = expMs - TOKEN_RENEW_MARGIN_MS
            return jwt
        }
    }

    private fun expiryOf(jwt: String): Long? = runCatching {
        val payloadBytes = Base64.decode(jwt.split('.')[1], Base64.URL_SAFE or Base64.NO_WRAP)
        val obj = gson.fromJson(String(payloadBytes), JsonObject::class.java)
        obj.get("exp").asLong * 1000L
    }.getOrNull()

    private fun isAttached(prev: String, next: String): Boolean {
        val lastChar = prev.lastOrNull() ?: return true
        val firstChar = next.firstOrNull() ?: return true
        return firstChar in NO_SPACE_BEFORE || (isUnspaced(lastChar) && isUnspaced(firstChar))
    }

    private fun joinWords(words: List<String>): String = buildString {
        words.map { it.trim() }.filter { it.isNotEmpty() }.forEach { word ->
            val attached = word.first() in NO_SPACE_BEFORE ||
                (isNotEmpty() && isUnspaced(last()) && isUnspaced(word.first()))
            if (isNotEmpty() && !attached) append(' ')
            append(word)
        }
    }

    private fun isUnspaced(char: Char): Boolean = Character.UnicodeScript.of(char.code) in UNSPACED_SCRIPTS
}
