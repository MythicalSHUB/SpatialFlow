package com.codetrio.spatialflow.ui.library.recap.story.data

/**
 * Abstraction for Music Recap listening history.
 *
 * Implementations can plug in:
 * - On-device history (`SpatialFlowListeningRepository`, Room `history_events`)
 * - Spotify Web API (`/v1/me/top/artists` and `/v1/me/top/tracks`)
 * - Last.fm (`user.getTopArtists`, `user.getTopTracks`, `user.getTopAlbums`)
 * - Offline preview fixture (`FakeListeningRepository`)
 */
interface ListeningRepository {
    suspend fun getRecap(year: Int): ListeningRecapData
}
