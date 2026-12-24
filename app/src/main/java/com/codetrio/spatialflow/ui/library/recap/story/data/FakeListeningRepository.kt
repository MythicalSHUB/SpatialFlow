package com.codetrio.spatialflow.ui.library.recap.story.data

/**
 * Realistic sample repository enabling the entire 45.27s Music Recap to run
 * smoothly without login, network access, or populated local history.
 */
class FakeListeningRepository : ListeningRepository {

    override suspend fun getRecap(year: Int): ListeningRecapData = sampleRecap(year)

    companion object {
        fun sampleRecap(year: Int = 2026): ListeningRecapData {
            val art = listOf(
                RecapArtwork("a1", label = "SOLAR ECHOES", sublabel = "Aanya Verma", primaryColorArgb = 0xFFFDFF46.toInt(), secondaryColorArgb = 0xFF1F2421.toInt(), accentColorArgb = 0xFFFF9F1C.toInt()),
                RecapArtwork("a2", label = "NEON RAIN", sublabel = "Kai & The Drift", primaryColorArgb = 0xFF7BF1A8.toInt(), secondaryColorArgb = 0xFF0B2545.toInt(), accentColorArgb = 0xFF1D9A6C.toInt()),
                RecapArtwork("a3", label = "VELVET DUSK", sublabel = "Mina Sato", primaryColorArgb = 0xFFF04069.toInt(), secondaryColorArgb = 0xFF2B193D.toInt(), accentColorArgb = 0xFFFFB3E6.toInt()),
                RecapArtwork("a4", label = "GLASS HARBOR", sublabel = "Rohan Malik", primaryColorArgb = 0xFF4CC9F0.toInt(), secondaryColorArgb = 0xFF1D1E2C.toInt(), accentColorArgb = 0xFF7209B7.toInt()),
                RecapArtwork("a5", label = "AFTERHOURS", sublabel = "Nora Lin", primaryColorArgb = 0xFFFFB703.toInt(), secondaryColorArgb = 0xFF3A0CA3.toInt(), accentColorArgb = 0xFFFB8500.toInt()),
                RecapArtwork("a6", label = "STATIC BLOOM", sublabel = "Aanya Verma", primaryColorArgb = 0xFFF72585.toInt(), secondaryColorArgb = 0xFF231942.toInt(), accentColorArgb = 0xFFB5179E.toInt()),
                RecapArtwork("a7", label = "WARM VINYL", sublabel = "Kai & The Drift", primaryColorArgb = 0xFF90BE6D.toInt(), secondaryColorArgb = 0xFF264653.toInt(), accentColorArgb = 0xFFE9C46A.toInt()),
                RecapArtwork("a8", label = "CHROME SKY", sublabel = "Dev Kapoor", primaryColorArgb = 0xFF56CFE1.toInt(), secondaryColorArgb = 0xFF14213D.toInt(), accentColorArgb = 0xFFFF006E.toInt()),
                RecapArtwork("a9", label = "LATE TRAIN", sublabel = "Mina Sato", primaryColorArgb = 0xFFFF6B6B.toInt(), secondaryColorArgb = 0xFF2B2D42.toInt(), accentColorArgb = 0xFFFFD166.toInt()),
                RecapArtwork("a10", label = "PULSE LINE", sublabel = "Rohan Malik", primaryColorArgb = 0xFFAACC00.toInt(), secondaryColorArgb = 0xFF101820.toInt(), accentColorArgb = 0xFF38B000.toInt()),
                RecapArtwork("a11", label = "MIRAGE TAPE", sublabel = "Nora Lin", primaryColorArgb = 0xFFFF8FAB.toInt(), secondaryColorArgb = 0xFF3D0066.toInt(), accentColorArgb = 0xFFFFE5EC.toInt()),
                RecapArtwork("a12", label = "SUBWAY GOLD", sublabel = "Aanya Verma", primaryColorArgb = 0xFFFEE440.toInt(), secondaryColorArgb = 0xFF191716.toInt(), accentColorArgb = 0xFFFF5E5B.toInt()),
                RecapArtwork("a13", label = "BLUE SHIFT", sublabel = "Dev Kapoor", primaryColorArgb = 0xFF00BBF9.toInt(), secondaryColorArgb = 0xFF0B132B.toInt(), accentColorArgb = 0xFF00F5D4.toInt()),
                RecapArtwork("a14", label = "PAPER MOON", sublabel = "Mina Sato", primaryColorArgb = 0xFFDA70D6.toInt(), secondaryColorArgb = 0xFF1E1E24.toInt(), accentColorArgb = 0xFFFFC8DD.toInt())
            )

            val artists = listOf(
                RecapArtist(
                    id = "artist_1",
                    name = "Aanya Verma",
                    playCount = 412,
                    totalMinutes = 1480L,
                    artwork = art[0],
                    galleryArtworks = listOf(art[0], art[5], art[11], art[4])
                ),
                RecapArtist(
                    id = "artist_2",
                    name = "Kai & The Drift",
                    playCount = 289,
                    totalMinutes = 1042L,
                    artwork = art[1],
                    galleryArtworks = listOf(art[1], art[6], art[7], art[9], art[12], art[2])
                ),
                RecapArtist(
                    id = "artist_3",
                    name = "Mina Sato",
                    playCount = 214,
                    totalMinutes = 768L,
                    artwork = art[2],
                    galleryArtworks = listOf(art[2], art[8], art[13])
                ),
                RecapArtist(
                    id = "artist_4",
                    name = "Rohan Malik",
                    playCount = 168,
                    totalMinutes = 594L,
                    artwork = art[3],
                    galleryArtworks = listOf(art[3], art[9])
                ),
                RecapArtist(
                    id = "artist_5",
                    name = "Nora Lin",
                    playCount = 143,
                    totalMinutes = 502L,
                    artwork = art[4],
                    galleryArtworks = listOf(art[4], art[10])
                )
            )

            val tracks = listOf(
                RecapTrack("t1", "Solar Echoes", "Aanya Verma", "Golden Hour Frequency", playCount = 109, durationMs = 214_000L, artwork = art[0]),
                RecapTrack("t2", "Neon Rain", "Kai & The Drift", "Midnight Platforms", playCount = 94, durationMs = 198_000L, artwork = art[1]),
                RecapTrack("t3", "Velvet Dusk", "Mina Sato", "Nocturne Tape", playCount = 87, durationMs = 226_000L, artwork = art[2]),
                RecapTrack("t4", "Glass Harbor", "Rohan Malik", "Low Tide Signals", playCount = 76, durationMs = 205_000L, artwork = art[3]),
                RecapTrack("t5", "Afterhours Drive", "Nora Lin", "City Static", playCount = 71, durationMs = 232_000L, artwork = art[4]),
                RecapTrack("t6", "Static Bloom", "Aanya Verma", "Golden Hour Frequency", playCount = 68, durationMs = 189_000L, artwork = art[5]),
                RecapTrack("t7", "Warm Vinyl", "Kai & The Drift", "Midnight Platforms", playCount = 62, durationMs = 212_000L, artwork = art[6]),
                RecapTrack("t8", "Chrome Sky", "Dev Kapoor", "Hyperdrive EP", playCount = 59, durationMs = 194_000L, artwork = art[7]),
                RecapTrack("t9", "Late Train Home", "Mina Sato", "Nocturne Tape", playCount = 54, durationMs = 240_000L, artwork = art[8]),
                RecapTrack("t10", "Pulse Line", "Rohan Malik", "Low Tide Signals", playCount = 48, durationMs = 182_000L, artwork = art[9]),
                RecapTrack("t11", "Mirage Tape", "Nora Lin", "City Static", playCount = 45, durationMs = 201_000L, artwork = art[10]),
                RecapTrack("t12", "Subway Gold", "Aanya Verma", "Golden Hour Frequency", playCount = 41, durationMs = 219_000L, artwork = art[11]),
                RecapTrack("t13", "Blue Shift", "Dev Kapoor", "Hyperdrive EP", playCount = 38, durationMs = 227_000L, artwork = art[12]),
                RecapTrack("t14", "Paper Moon", "Mina Sato", "Nocturne Tape", playCount = 35, durationMs = 208_000L, artwork = art[13])
            )

            val albums = listOf(
                RecapAlbum("al1", "Golden Hour Frequency", "Aanya Verma", playCount = 218, artwork = art[0]),
                RecapAlbum("al2", "Midnight Platforms", "Kai & The Drift", playCount = 156, artwork = art[1]),
                RecapAlbum("al3", "Nocturne Tape", "Mina Sato", playCount = 141, artwork = art[2]),
                RecapAlbum("al4", "Low Tide Signals", "Rohan Malik", playCount = 124, artwork = art[3]),
                RecapAlbum("al5", "City Static", "Nora Lin", playCount = 116, artwork = art[4])
            )

            val genres = listOf(
                RecapGenre("indie synth-pop", playCount = 468, shareFraction = 0.34f),
                RecapGenre("dreamwave", playCount = 312, shareFraction = 0.23f),
                RecapGenre("lo-fi electronic", playCount = 264, shareFraction = 0.19f),
                RecapGenre("alt r&b", playCount = 210, shareFraction = 0.15f)
            )

            val copy = RecapCopyGenerator.generate(
                year = year,
                userHandle = "LISTENER",
                topArtistName = artists.first().name,
                secondArtistName = artists[1].name,
                topTrackTitle = tracks.first().title,
                topTrackPlayCount = tracks.first().playCount,
                topMood = genres.first().name,
                personalityTitle = "Night Cruiser",
                totalMinutes = 4_820L,
                totalPlays = 1_412,
                peakHour = 23,
                listeningStreakDays = 19,
                longestSessionMinutes = 148L
            )

            return ListeningRecapData(
                year = year,
                appName = "SPATIALFLOW",
                userHandle = "LISTENER",
                totalMinutes = 4_820L,
                totalPlays = 1_412,
                topArtists = artists,
                topTracks = tracks,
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
                isSampleData = true
            )
        }
    }
}
