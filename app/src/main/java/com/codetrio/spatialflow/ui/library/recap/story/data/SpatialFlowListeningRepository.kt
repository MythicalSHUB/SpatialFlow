package com.codetrio.spatialflow.ui.library.recap.story.data

import com.codetrio.spatialflow.ui.explore.resizeCDN
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.util.Calendar
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Adapter connecting SpatialFlow's real on-device Room/ViewModel listening recap
 * to the clean [ListeningRepository] contract. Falls back gracefully to
 * [FakeListeningRepository] when history has fewer than 3 tracks or 2 artists.
 */
class SpatialFlowListeningRepository(
    private val recapProvider: () -> PlayerSharedViewModel.ListeningRecap?,
    private val artistImageProvider: (String) -> String? = { null },
    private val suspendArtistImageProvider: (suspend (String) -> String?)? = null,
    private val audioUriProvider: (String) -> String? = { null },
    private val userHandleProvider: () -> String = { "SPATIALFLOW" },
    private val fallback: ListeningRepository = FakeListeningRepository()
) : ListeningRepository {

    override suspend fun getRecap(year: Int): ListeningRecapData {
        val raw = recapProvider()
        val fetchedArtistUrls: Map<String, String> = if (raw != null && suspendArtistImageProvider != null) {
            coroutineScope {
                raw.topArtists
                    .take(6)
                    .map { artist ->
                        async {
                            val fetched = runCatching { suspendArtistImageProvider.invoke(artist.artist) }.getOrNull()
                            artist.artist to fetched
                        }
                    }
                    .awaitAll()
                    .mapNotNull { (name, url) -> url?.takeIf { it.isNotBlank() }?.let { name to it } }
                    .toMap()
            }
        } else {
            emptyMap()
        }
        return buildRecapSync(
            year = year,
            raw = raw,
            artistImageProvider = { name -> fetchedArtistUrls[name] ?: artistImageProvider(name) },
            audioUriProvider = audioUriProvider,
            userHandleProvider = userHandleProvider,
            fallback = FakeListeningRepository.sampleRecap(year)
        )
    }

    companion object {
        fun buildRecapSync(
            year: Int,
            raw: PlayerSharedViewModel.ListeningRecap?,
            artistImageProvider: (String) -> String? = { null },
            audioUriProvider: (String) -> String? = { null },
            userHandleProvider: () -> String = { "SPATIALFLOW" },
            fallback: ListeningRecapData = FakeListeningRepository.sampleRecap(year)
        ): ListeningRecapData {
            if (raw == null || raw.topSongs.size < 3 || raw.topArtists.size < 2) {
                return fallback
            }
            val fallbackSample = fallback
            val paletteSeeds = fallbackSample.galleryPool

        val tracks = raw.topSongs.mapIndexed { idx, song ->
            val seed = paletteSeeds[idx % paletteSeeds.size]
            val rawUrl = song.thumbnailUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            val hiResUrl = rawUrl?.resizeCDN(1080)
            val art = RecapArtwork(
                id = "track_${song.songId}_$idx",
                url = hiResUrl,
                fallbackUrl = rawUrl,
                label = song.title.uppercase(),
                sublabel = song.artist,
                primaryColorArgb = seed.primaryColorArgb,
                secondaryColorArgb = seed.secondaryColorArgb,
                accentColorArgb = seed.accentColorArgb
            )
            RecapTrack(
                id = song.songId,
                title = song.title,
                artist = song.artist,
                albumTitle = raw.musicEra.title.ifBlank { song.artist },
                artworkUrl = hiResUrl ?: rawUrl,
                audioPreviewUrl = audioUriProvider(song.songId),
                playCount = song.count,
                durationMs = if (song.count > 0 && song.totalMinutes > 0L) (song.totalMinutes * 60_000L) / song.count else 0L,
                artwork = art,
                totalMinutes = song.totalMinutes
            )
        }

        // Pad track pool smoothly if fewer than 12 so walls/clusters look dense
        val denseTracks = if (tracks.size >= 12) tracks else {
            val repeated = mutableListOf<RecapTrack>()
            var i = 0
            while (repeated.size < 12) {
                val base = tracks[i % tracks.size]
                repeated.add(
                    if (i < tracks.size) base
                    else base.copy(
                        id = "${base.id}_r$i",
                        artwork = base.artwork.copy(id = "${base.artwork.id}_r$i")
                    )
                )
                i++
            }
            repeated
        }

        val artists = raw.topArtists.mapIndexed { idx, artist ->
            fun cleanUrl(u: String?): String? =
                u?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

            val rawArtistUrl = cleanUrl(artistImageProvider(artist.artist))
                ?: cleanUrl(artist.thumbnailUrl)
                ?: cleanUrl(raw.topSongs.firstOrNull { it.artist.equals(artist.artist, ignoreCase = true) }?.thumbnailUrl)
            val resolvedUrl = rawArtistUrl?.resizeCDN(1080)
            val seed = paletteSeeds[(idx + 1) % paletteSeeds.size]
            val primaryArt = RecapArtwork(
                id = "artist_${idx}_${artist.artist}",
                url = resolvedUrl,
                fallbackUrl = rawArtistUrl,
                label = artist.artist.uppercase(),
                sublabel = "${artist.count} plays",
                primaryColorArgb = seed.primaryColorArgb,
                secondaryColorArgb = seed.secondaryColorArgb,
                accentColorArgb = seed.accentColorArgb
            )
            RecapArtist(
                id = "artist_$idx",
                name = artist.artist,
                imageUrl = resolvedUrl,
                playCount = artist.count,
                totalMinutes = artist.totalMinutes,
                artwork = primaryArt,
                // Keep each artist's gallery strictly anchored to their real artist portrait first
                // so Scenes 10 & 11 showcase the actual artist instead of unrelated song covers.
                galleryArtworks = listOf(primaryArt)
            )
        }

        val albums = if (raw.topAlbums.isNotEmpty()) {
            raw.topAlbums.take(5).mapIndexed { idx, a ->
                val seed = paletteSeeds[(idx + 2) % paletteSeeds.size]
                val rawUrl = a.coverUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                val hiResUrl = rawUrl?.resizeCDN(1080)
                val art = RecapArtwork(
                    id = "album_${a.id}_$idx",
                    url = hiResUrl,
                    fallbackUrl = rawUrl,
                    label = a.title.uppercase(),
                    sublabel = a.artist,
                    primaryColorArgb = seed.primaryColorArgb,
                    secondaryColorArgb = seed.secondaryColorArgb,
                    accentColorArgb = seed.accentColorArgb
                )
                RecapAlbum(
                    id = a.id,
                    title = a.title,
                    artist = a.artist,
                    artworkUrl = hiResUrl ?: rawUrl,
                    playCount = a.plays,
                    artwork = art
                )
            }
        } else {
            denseTracks
                .distinctBy { it.artworkUrl ?: it.title }
                .take(5)
                .mapIndexed { idx, t ->
                    RecapAlbum(
                        id = "album_$idx",
                        title = t.title,
                        artist = t.artist,
                        artworkUrl = t.artworkUrl,
                        playCount = t.playCount,
                        artwork = t.artwork
                    )
                }
        }

        val topTrack = tracks.first()
        val timeMixLabel = when (((raw.peakHour % 24) + 24) % 24) {
            in 5..10 -> "morning replays"
            in 11..15 -> "midday rotation"
            in 16..19 -> "golden-hour mix"
            in 20..22 -> "evening rotation"
            else -> "late-night sessions"
        }
        val genres = listOf(
            RecapGenre(topTrack.title, topTrack.playCount.coerceAtLeast(1), 0.42f),
            RecapGenre(timeMixLabel, (raw.totalPlayCount * 0.28f).toInt().coerceAtLeast(1), 0.28f)
        )
        val resolvedYear = year.takeIf { it in 2000..2100 }
            ?: Calendar.getInstance().get(Calendar.YEAR)
        val handle = userHandleProvider().trim().ifBlank { "LISTENER" }.uppercase()
        val copy = RecapCopyGenerator.generate(
            year = resolvedYear,
            userHandle = handle,
            topArtistName = artists.first().name,
            secondArtistName = artists.getOrElse(1) { artists.first() }.name,
            topTrackTitle = topTrack.title,
            topTrackPlayCount = topTrack.playCount,
            topMood = raw.peakMood,
            personalityTitle = raw.personality.title,
            totalMinutes = raw.totalMinutes,
            totalPlays = raw.totalPlayCount,
            peakHour = raw.peakHour,
            listeningStreakDays = raw.listeningStreakDays,
            longestSessionMinutes = raw.longestSessionMinutes
        )

            return ListeningRecapData(
                year = resolvedYear,
                appName = "SPATIALFLOW",
                userHandle = handle,
                totalMinutes = raw.totalMinutes.coerceAtLeast(1L),
                totalPlays = raw.totalPlayCount.coerceAtLeast(1),
                topArtists = artists,
                topTracks = denseTracks,
                topAlbums = albums,
                topGenres = genres,
                highlightMomentCaption = copy.highlightMomentCaption,
                supportingLine = copy.supportingLine,
                wallCaption = copy.wallCaption,
                statementLeadHeadline = copy.statementLeadHeadline,
                cardsOutroHeadline = copy.cardsOutroHeadline,
                crewIntroHeadline = copy.crewIntroHeadline,
                crewCaption = copy.crewCaption,
                legendCaption = copy.legendCaption,
                isSampleData = false,
                uniqueSongCount = raw.uniqueSongCount.takeIf { it > 0 } ?: raw.topSongs.size
            )
        }
    }
}
