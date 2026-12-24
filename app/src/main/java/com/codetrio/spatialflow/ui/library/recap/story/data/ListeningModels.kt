package com.codetrio.spatialflow.ui.library.recap.story.data

import androidx.compose.runtime.Immutable

/**
 * Artwork source for recap cards, mosaics, and artist highlights.
 * Allows seamless rendering whether real URLs/local URIs are available or
 * deterministic procedural artwork is used in offline/demo mode.
 */
@Immutable
data class RecapArtwork(
    val id: String,
    val url: String? = null,
    val fallbackUrl: String? = null,
    val label: String = "",
    val sublabel: String = "",
    val primaryColorArgb: Int = 0xFFFDFF46.toInt(),
    val secondaryColorArgb: Int = 0xFF1F1B24.toInt(),
    val accentColorArgb: Int = 0xFFF04069.toInt()
)

@Immutable
data class RecapArtist(
    val id: String,
    val name: String,
    val imageUrl: String? = null,
    val playCount: Int,
    val totalMinutes: Long,
    val artwork: RecapArtwork,
    val galleryArtworks: List<RecapArtwork> = listOf(artwork)
)

@Immutable
data class RecapTrack(
    val id: String,
    val title: String,
    val artist: String,
    val albumTitle: String,
    val artworkUrl: String? = null,
    val audioPreviewUrl: String? = null,
    val playCount: Int,
    val durationMs: Long,
    val artwork: RecapArtwork,
    val totalMinutes: Long = 0L
)

@Immutable
data class RecapAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val playCount: Int,
    val artwork: RecapArtwork
)

@Immutable
data class RecapGenre(
    val name: String,
    val playCount: Int,
    val shareFraction: Float
)

/**
 * Complete domain payload consumed by the 13-scene Music Recap timeline.
 */
@Immutable
data class ListeningRecapData(
    val year: Int,
    val appName: String = "SPATIALFLOW",
    val userHandle: String,
    val totalMinutes: Long,
    val totalPlays: Int,
    val topArtists: List<RecapArtist>,
    val topTracks: List<RecapTrack>,
    val topAlbums: List<RecapAlbum>,
    val topGenres: List<RecapGenre>,
    val highlightMomentCaption: String,
    val supportingLine: String,
    val wallCaption: String = "Only your queue sounds\nlike this",
    val statementLeadHeadline: String = "You stayed locked\ninto",
    val cardsOutroHeadline: String = "Then came this one",
    val crewIntroHeadline: String = "Who ran your queue?",
    val crewCaption: String = "Always in your queue",
    val legendCaption: String = "Unmatched all year",
    val isSampleData: Boolean = false,
    val uniqueSongCount: Int = topTracks.size
) {
    val topArtist: RecapArtist get() = topArtists.first()
    val secondArtist: RecapArtist get() = topArtists.getOrElse(1) { topArtists.first() }
    val topTrack: RecapTrack get() = topTracks.first()
    val topGenre: RecapGenre get() = topGenres.firstOrNull() ?: RecapGenre("Midnight Pop", totalPlays, 0.35f)
    val shortYear: String get() = (year % 100).toString().padStart(2, '0')
    val yearPrefix: String get() = (year / 100).toString().padStart(2, '0')

    /**
     * Pool of distinct artworks for the dense Scene 4 wall, Scene 2 rapid montage,
     * and Scene 12 organic blob cluster.
     */
    val galleryPool: List<RecapArtwork> by lazy {
        val all = buildList {
            addAll(topTracks.map { it.artwork })
            addAll(topAlbums.map { it.artwork })
            addAll(topArtists.flatMap { it.galleryArtworks })
        }
        all.ifEmpty { listOf(RecapArtwork("fallback")) }
    }
}
