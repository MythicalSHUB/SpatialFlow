package com.codetrio.spatialflow.ui.spotify

import com.codetrio.spatialflow.data.innertube.OnlineSong
import com.codetrio.spatialflow.data.innertube.SearchFilter
import com.codetrio.spatialflow.data.innertube.SearchItem
import com.codetrio.spatialflow.data.innertube.YouTubeMusic
import com.codetrio.spatialflow.data.sourcepool.TrackMatching
import com.codetrio.spatialflow.data.spotify.SpotifyTrack
import com.codetrio.spatialflow.data.spotify.buildSearchQuery
import com.codetrio.spatialflow.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private val spotifyResolutionCache = ConcurrentHashMap<String, SongItem>()

/**
 * Strips noisy metadata tags from Spotify titles that cause YouTube Music searches to fail.
 * Handles: (feat. ...), [feat. ...], (with ...), - Remastered..., - Single Version, etc.
 */
fun cleanSpotifyTrackTitle(raw: String): String {
    return raw
        .replace(Regex("(?i)\\s*\\((feat\\.|featuring|with|ft\\.|remastered|remaster|radio edit|deluxe|bonus track|instrumental|explicit|original mix)[^)]*\\)"), "")
        .replace(Regex("(?i)\\s*\\[(feat\\.|featuring|with|ft\\.|remastered|remaster|radio edit|deluxe|bonus track|instrumental|explicit|original mix)[^\\]]*\\]"), "")
        .replace(Regex("(?i)\\s*-\\s*(remastered|remaster|single version|radio edit|album version|live).*$"), "")
        .trim()
}

/**
 * Resolves a SpotifyTrack to a playable YouTube Music SongItem with in-memory caching
 * and multi-tier fallback matching to prevent "NO YT music search found" errors.
 */
internal suspend fun SpotifyTrack.resolveForPlayback(): SongItem? {
    val key = id.ifEmpty { buildSearchQuery() }
    spotifyResolutionCache[key]?.let { return it }

    val wantedArtists = artists.map { it.name.trim() }.filter { it.isNotBlank() }
    val rawArtist = wantedArtists.firstOrNull().orEmpty()
    val rawTitle = name.trim()
    val wantedDurationMs = durationMs.toLong().takeIf { it > 0L }
    val cleanedTitle = cleanSpotifyTrackTitle(rawTitle)
    val cleanedQuery = if (rawArtist.isNotBlank()) "$rawArtist $cleanedTitle" else cleanedTitle
    val rawQuery = if (rawArtist.isNotBlank()) "$rawArtist $rawTitle" else rawTitle

    var match: OnlineSong? = null

    // Tier 1: Cleaned query with SONGS catalog filter
    match = searchAndExtractSong(cleanedQuery, SearchFilter.SONGS, rawTitle, wantedArtists, wantedDurationMs)

    // Tier 2: Cleaned query unfiltered (allows Music Video / Topic songs)
    if (match == null) {
        match = searchAndExtractSong(cleanedQuery, null, rawTitle, wantedArtists, wantedDurationMs)
    }

    // Tier 3: Raw query with SONGS filter (if different from cleaned)
    if (match == null && rawQuery != cleanedQuery) {
        match = searchAndExtractSong(rawQuery, SearchFilter.SONGS, rawTitle, wantedArtists, wantedDurationMs)
    }

    // Tier 4: Raw query unfiltered
    if (match == null && rawQuery != cleanedQuery) {
        match = searchAndExtractSong(rawQuery, null, rawTitle, wantedArtists, wantedDurationMs)
    }

    // Tier 5: Cleaned title only (strictly verified against wanted artist + title + duration)
    if (match == null && cleanedTitle.isNotBlank() && rawArtist.isNotBlank()) {
        match = searchAndExtractSong(cleanedTitle, SearchFilter.SONGS, rawTitle, wantedArtists, wantedDurationMs)
            ?: searchAndExtractSong(cleanedTitle, null, rawTitle, wantedArtists, wantedDurationMs)
    }

    if (match == null) return null

    val song = SongItem.createOnlineSong(
        videoId = match.videoId,
        title = match.title,
        artist = match.artist,
        streamUrl = "",
        durationMs = match.durationMs,
        thumbnailUrl = match.thumbnailUrl,
        artistId = match.artistId,
        isExplicit = match.isExplicit,
    )
    spotifyResolutionCache[key] = song
    return song
}

internal fun selectBestSpotifyCandidate(
    candidates: List<OnlineSong>,
    wantedTitle: String,
    wantedArtists: List<String>,
    wantedDurationMs: Long?
): OnlineSong? {
    return candidates
        .asSequence()
        .filter { it.videoId.isNotBlank() }
        .map { candidate ->
            val cleanedArtist = candidate.artist.replace(Regex("(?i)\\s*-\\s*topic$"), "").trim()
            val artistVariants = (cleanedArtist.split(Regex("[,&•]|\\b(?:feat\\.?|ft\\.?|featuring|x)\\b", RegexOption.IGNORE_CASE))
                .map { it.trim() } + cleanedArtist)
                .filter { it.isNotBlank() }
                .distinct()
                .ifEmpty { listOf("") }
            val candDurMs = candidate.durationMs.takeIf { it > 0L }
            val bestScore = artistVariants.maxOf { artistVariant ->
                TrackMatching.score(
                    wantedTitle = wantedTitle,
                    wantedArtists = wantedArtists,
                    candidateTitle = candidate.title,
                    candidateArtist = artistVariant,
                    wantedDurationMs = wantedDurationMs,
                    candidateDurationMs = candDurMs
                )
            }
            candidate to bestScore
        }
        .filter { (_, score) -> score >= TrackMatching.MIN_MATCH_SCORE }
        .maxByOrNull { (_, score) -> score }
        ?.first
}

private suspend fun searchAndExtractSong(
    query: String,
    filter: SearchFilter?,
    wantedTitle: String,
    wantedArtists: List<String>,
    wantedDurationMs: Long?
): OnlineSong? {
    val result = YouTubeMusic.search(query, filter).getOrNull() ?: return null
    if (result.items.isEmpty()) return null

    val candidates = buildList {
        result.items.forEach { item ->
            when (item) {
                is SearchItem.Song -> add(item.song)
                is SearchItem.TopResult -> item.song?.let(::add)
                else -> Unit
            }
        }
    }
    return selectBestSpotifyCandidate(
        candidates = candidates,
        wantedTitle = wantedTitle,
        wantedArtists = wantedArtists,
        wantedDurationMs = wantedDurationMs
    )
}

/**
 * Resolves multiple SpotifyTracks in parallel with coroutines for maximum throughput.
 */
internal suspend fun List<SpotifyTrack>.resolveBatchForPlayback(limit: Int = 10): List<SongItem> = withContext(Dispatchers.IO) {
    val targetTracks = take(limit)
    coroutineScope {
        targetTracks.map { track ->
            async { track.resolveForPlayback() }
        }.awaitAll().filterNotNull()
    }
}
