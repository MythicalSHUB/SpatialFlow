package com.codetrio.spatialflow.data.lyrics.providers

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import kotlin.math.abs

internal data class DirectTrackCandidate<T>(
    val titles: List<String>,
    val artists: List<String>,
    val durationSec: Int,
    val ref: T
)

internal data class DirectTimedWord(val text: String, val startMs: Long, val endMs: Long)

internal data class DirectTimedLine(
    val startMs: Long,
    val text: String,
    val words: List<DirectTimedWord> = emptyList()
)

internal object DirectLyricsHelper {

    private const val DURATION_TOLERANCE_SEC = 8
    private const val HEAD_CREDIT_WINDOW = 15
    private const val TAIL_CREDIT_WINDOW = 6
    private const val INSTRUMENTAL_MARKER = "纯音乐"
    private val DECORATIONS = Regex("""\s*[(（\[【「『《].*?[)）\]】」』》]""")
    private val LRC_LINE_REGEX = Regex("""^\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?](.*)$""")
    private val CREDIT_REGEX = Regex("""^[^:：]{1,24}[:：].+$""")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    fun httpGet(
        client: OkHttpClient,
        url: String,
        params: Map<String, String> = emptyMap()
    ): String? {
        val urlBuilder = url.toHttpUrl().newBuilder()
        params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "SpatialFlow/1.8 (Android)")
            .get()
            .build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }

    fun httpPostJson(
        client: OkHttpClient,
        url: String,
        jsonBody: String,
        bearerToken: String? = null
    ): String? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "SpatialFlow/1.8 (Android)")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        return client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }

    fun <T> List<DirectTrackCandidate<T>>.bestMatch(
        title: String,
        artist: String,
        durationSec: Int
    ): T? {
        val wantedTitle = normalize(title)
        val wantedArtist = normalize(artist)
        if (wantedTitle.isEmpty()) return null
        return asSequence()
            .filter { durationSec <= 0 || abs(it.durationSec - durationSec) <= DURATION_TOLERANCE_SEC }
            .map { it to titleScore(it, wantedTitle) }
            .filter { (_, score) -> score > 0 }
            .maxByOrNull { (candidate, score) -> score + artistScore(candidate, wantedArtist) }
            ?.first
            ?.ref
    }

    private fun titleScore(candidate: DirectTrackCandidate<*>, wantedTitle: String): Int =
        candidate.titles.map(::normalize).filter { it.isNotEmpty() }.maxOfOrNull { title ->
            when {
                title == wantedTitle -> 2
                title.contains(wantedTitle) || wantedTitle.contains(title) -> 1
                else -> 0
            }
        } ?: 0

    private fun artistScore(candidate: DirectTrackCandidate<*>, wantedArtist: String): Int {
        if (wantedArtist.isEmpty()) return 0
        val matches = candidate.artists.map(::normalize).any { name ->
            name.isNotEmpty() && (wantedArtist.contains(name) || name.contains(wantedArtist))
        }
        return if (matches) 2 else 0
    }

    private fun normalize(text: String): String =
        text.replace(DECORATIONS, "").lowercase().filter { it.isLetterOrDigit() }

    fun parseLrc(lrc: String): List<DirectTimedLine> = lrc.lineSequence().mapNotNull { raw ->
        val match = LRC_LINE_REGEX.matchEntire(raw.trim()) ?: return@mapNotNull null
        val (minutes, seconds, fraction, text) = match.destructured
        val millis = fraction.padEnd(3, '0').take(3).toLong()
        DirectTimedLine(minutes.toLong() * 60_000 + seconds.toLong() * 1000 + millis, text.trim())
    }.toList()

    private fun DirectTimedLine.isCredit(): Boolean {
        if (!CREDIT_REGEX.matches(text)) return false
        val label = text.substringBefore(':').substringBefore('：').trim()
        return label.split(' ').size <= 4
    }

    fun List<DirectTimedLine>.withoutCredits(): List<DirectTimedLine> {
        val body = drop(take(HEAD_CREDIT_WINDOW).indexOfLast { it.isCredit() } + 1)
        val tailStart = (body.size - TAIL_CREDIT_WINDOW).coerceAtLeast(0)
        val tailCut = body.subList(tailStart, body.size).indexOfFirst { it.isCredit() }
        return if (tailCut == -1) body else body.subList(0, tailStart + tailCut)
    }

    fun List<DirectTimedLine>.hasLyrics(): Boolean {
        val sung = filter { it.text.isNotBlank() }
        return sung.isNotEmpty() && sung.none { INSTRUMENTAL_MARKER in it.text }
    }

    /**
     * Emits Enhanced LRC (`[mm:ss.xxx]<mm:ss.xxx>word`) when word timings are present
     * so SpatialFlow's Gramophone LrcParser preserves word-by-word karaoke timing.
     */
    fun List<DirectTimedLine>.toEnhancedLrc(): String = buildString {
        this@toEnhancedLrc.forEach { line ->
            append(stampBracket(line.startMs))
            if (line.words.isNotEmpty()) {
                line.words.forEach { w ->
                    append(stampAngle(w.startMs)).append(w.text)
                }
                val lastEnd = line.words.last().endMs
                if (lastEnd > line.words.last().startMs) {
                    append(stampAngle(lastEnd))
                }
            } else {
                append(line.text)
            }
            append('\n')
        }
    }.trimEnd()

    private fun stampBracket(ms: Long): String =
        String.format(Locale.US, "[%02d:%02d.%03d]", ms / 60_000, ms / 1000 % 60, ms % 1000)

    private fun stampAngle(ms: Long): String =
        String.format(Locale.US, "<%02d:%02d.%03d>", ms / 60_000, ms / 1000 % 60, ms % 1000)
}
