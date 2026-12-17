package com.codetrio.spatialflow.ui.spotify

import com.codetrio.spatialflow.data.innertube.OnlineSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpotifyPlaybackMatchingTest {

    private fun song(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long
    ) = OnlineSong(
        videoId = videoId,
        title = title,
        artist = artist,
        durationMs = durationMs
    )

    @Test
    fun selectBestSpotifyCandidate_skipsWrongFirstResultAndPicksExactTrack() {
        val wrongFirst = song(
            videoId = "wrong000001",
            title = "Midnight Rain (Slowed + Reverb)",
            artist = "Random Lofi Maker",
            durationMs = 210_000L
        )
        val unrelatedSameWord = song(
            videoId = "wrong000002",
            title = "Midnight",
            artist = "Other Singer",
            durationMs = 174_000L
        )
        val exact = song(
            videoId = "exact000003",
            title = "Midnight Rain",
            artist = "Taylor Swift",
            durationMs = 174_000L
        )

        val picked = selectBestSpotifyCandidate(
            candidates = listOf(wrongFirst, unrelatedSameWord, exact),
            wantedTitle = "Midnight Rain",
            wantedArtists = listOf("Taylor Swift"),
            wantedDurationMs = 174_789L
        )

        assertEquals("exact000003", picked?.videoId)
    }

    @Test
    fun selectBestSpotifyCandidate_handlesCollabArtistStringsAndTopicSuffix() {
        val collab = song(
            videoId = "collab00001",
            title = "Tum Hi Ho",
            artist = "Pritam, Arijit Singh, Mithoon - Topic",
            durationMs = 262_000L
        )

        val picked = selectBestSpotifyCandidate(
            candidates = listOf(collab),
            wantedTitle = "Tum Hi Ho",
            wantedArtists = listOf("Arijit Singh"),
            wantedDurationMs = 262_500L
        )

        assertEquals("collab00001", picked?.videoId)
    }

    @Test
    fun selectBestSpotifyCandidate_rejectsTotallyUnrelatedTracks() {
        val wrongArtist = song(
            videoId = "random00001",
            title = "Blinding Lights",
            artist = "Karaoke Diamonds",
            durationMs = 200_000L
        )
        val durationMismatch = song(
            videoId = "random00002",
            title = "Blinding Lights",
            artist = "The Weeknd",
            durationMs = 260_000L
        )

        val picked = selectBestSpotifyCandidate(
            candidates = listOf(wrongArtist, durationMismatch),
            wantedTitle = "Blinding Lights",
            wantedArtists = listOf("The Weeknd"),
            wantedDurationMs = 200_000L
        )

        assertNull(picked)
    }
}
