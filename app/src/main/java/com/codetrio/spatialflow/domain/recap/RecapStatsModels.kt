package com.codetrio.spatialflow.domain.recap

import com.codetrio.spatialflow.domain.error.DataError
import com.codetrio.spatialflow.domain.error.Result
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private const val SESSION_GAP_MS = 10L * 60_000L
private const val STREAK_MONTH_MIN_MS = 20L * 60_000L
private const val MAX_TOP_SONGS = 20
private const val MAX_TOP_ARTISTS = 25

/**
 * Pure-Kotlin listening event consumed by [aggregateRecapStats] (zero Android/Room imports).
 */
data class RecapPlayEvent(
    val songId: String,
    val title: String,
    val artist: String,
    val albumId: String?,
    val albumName: String?,
    val artistId: String?,
    val thumbnailUrl: String?,
    val timestampMs: Long,
    val playTimeMs: Long
)

/**
 * Bounded query period covering Week, Month, Year, and All-Time tabs.
 */
sealed interface StatsRange {
    val startDate: LocalDate
    val endExclusiveDate: LocalDate
    val bucketCount: Int

    data class Week(val endInclusive: LocalDate) : StatsRange {
        override val startDate: LocalDate = endInclusive.minusDays(6)
        override val endExclusiveDate: LocalDate = endInclusive.plusDays(1)
        override val bucketCount: Int = 7
    }

    data class Month(val year: Int, val month: Int) : StatsRange {
        override val startDate: LocalDate = LocalDate.of(year, month, 1)
        override val endExclusiveDate: LocalDate = startDate.plusMonths(1)
        override val bucketCount: Int = startDate.lengthOfMonth()
    }

    data class Year(val year: Int) : StatsRange {
        override val startDate: LocalDate = LocalDate.of(year, 1, 1)
        override val endExclusiveDate: LocalDate = startDate.plusYears(1)
        override val bucketCount: Int = 12
    }

    data object AllTime : StatsRange {
        override val startDate: LocalDate = LocalDate.of(1970, 1, 1)
        override val endExclusiveDate: LocalDate = LocalDate.of(2200, 1, 1)
        override val bucketCount: Int = 12
    }

    fun startEpochMs(zoneId: ZoneId = ZoneId.systemDefault()): Long =
        if (this === AllTime) 0L else startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()

    fun endExclusiveEpochMs(zoneId: ZoneId = ZoneId.systemDefault()): Long =
        if (this === AllTime) Long.MAX_VALUE else endExclusiveDate.atStartOfDay(zoneId).toInstant().toEpochMilli()

    fun previous(): StatsRange? = when (this) {
        is Week -> Week(endInclusive.minusDays(7))
        is Month -> {
            val prev = startDate.minusMonths(1)
            Month(prev.year, prev.monthValue)
        }
        is Year -> Year(year - 1)
        AllTime -> null
    }
}

data class RecapSongStat(
    val songId: String,
    val title: String,
    val artist: String,
    val artistId: String?,
    val thumbnailUrl: String?,
    val albumId: String?,
    val albumName: String?,
    val playTimeMs: Long,
    val plays: Int
)

data class RecapArtistStat(
    val id: String,
    val name: String,
    val thumbnailUrl: String?,
    val playTimeMs: Long,
    val plays: Int,
    val topSong: RecapSongStat?
)

data class RecapAlbumStat(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val playTimeMs: Long,
    val plays: Int,
    val firstPlayDate: LocalDate
)

data class RecapArtistStreak(
    val name: String,
    val thumbnailUrl: String?,
    val firstMonth: Int,
    val lastMonth: Int
) {
    val months: Int get() = lastMonth - firstMonth + 1
}

data class RepeatDay(
    val song: RecapSongStat,
    val date: LocalDate,
    val plays: Int
)

data class ListeningHabits(
    val activeDays: Int,
    val elapsedDays: Int,
    val longestStreak: Int,
    val biggestDay: LocalDate?,
    val biggestDayMs: Long,
    val longestSessionMs: Long,
    val longestSessionStart: LocalDateTime?
)

data class RecapListeningStats(
    val range: StatsRange,
    val totalMs: Long,
    val plays: Int,
    val songCount: Int,
    val artistCount: Int,
    val albumCount: Int,
    val topSongs: List<RecapSongStat>,
    val topArtists: List<RecapArtistStat>,
    val topAlbums: List<RecapAlbumStat>,
    val weekdayMs: List<Long>,
    val hourMs: List<Long>,
    val bucketMs: List<Long>,
    val peakHour: Int,
    val habits: ListeningHabits?,
    val newSongs: List<RecapSongStat>,
    val newSongCount: Int,
    val newMs: Long,
    val repeat: RepeatDay?,
    val previousTotalMs: Long?,
    val previousIsPartial: Boolean,
    val artistStreak: RecapArtistStreak?
) {
    val isEmpty: Boolean get() = plays == 0
}

/**
 * Single-source local data contract for Recap analytics (per `android-data-layer`).
 */
interface RecapLocalDataSource {
    suspend fun loadStats(range: StatsRange): Result<RecapListeningStats, DataError.Local>
    suspend fun firstPlayDate(): Result<LocalDate?, DataError.Local>
    suspend fun firstPlayDateForArtist(artistName: String): Result<LocalDate?, DataError.Local>
}

/**
 * Pure-Kotlin listening-stats aggregation engine:
 * - Merges artists case-insensitively (`trim().lowercase()`) so duplicate casings never split entries.
 * - Ranks songs by `(plays DESC, playTimeMs DESC)`, artists by `playTimeMs DESC`, albums by `(plays DESC, playTimeMs DESC)`.
 * - Computes real streaks, 10-minute-gap sessions, biggest day, new finds, repeat day (`>= 3`), and artist month streak (`>= 20 min/mo`).
 */
fun aggregateRecapStats(
    range: StatsRange,
    events: List<RecapPlayEvent>,
    playedBeforeIds: Set<String> = emptySet(),
    previousTotalMs: Long? = null,
    previousIsPartial: Boolean = false,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault()
): RecapListeningStats {
    if (events.isEmpty()) {
        return RecapListeningStats(
            range = range,
            totalMs = 0L,
            plays = 0,
            songCount = 0,
            artistCount = 0,
            albumCount = 0,
            topSongs = emptyList(),
            topArtists = emptyList(),
            topAlbums = emptyList(),
            weekdayMs = List(7) { 0L },
            hourMs = List(24) { 0L },
            bucketMs = List(range.bucketCount) { 0L },
            peakHour = 12,
            habits = null,
            newSongs = emptyList(),
            newSongCount = 0,
            newMs = 0L,
            repeat = null,
            previousTotalMs = previousTotalMs,
            previousIsPartial = previousIsPartial,
            artistStreak = null
        )
    }

    class SongAcc(
        val songId: String,
        var title: String,
        var artist: String,
        var artistId: String?,
        var thumb: String?,
        var albumId: String?,
        var albumName: String?
    ) {
        var ms = 0L
        var plays = 0
    }

    class AlbumAcc(
        val id: String,
        val title: String,
        val artist: String,
        var cover: String?
    ) {
        var ms = 0L
        var plays = 0
        var firstTimestampMs = Long.MAX_VALUE
    }

    val perSong = LinkedHashMap<String, SongAcc>()
    val perAlbum = LinkedHashMap<String, AlbumAcc>()
    val weekday = LongArray(7)
    val hour = LongArray(24)
    val buckets = LongArray(range.bucketCount)
    val dayMs = HashMap<LocalDate, Long>()
    val daySongPlays = HashMap<LocalDate, HashMap<String, Int>>()
    val monthArtistMs = Array(12) { HashMap<String, Long>() }
    val monthArtistDisplay = HashMap<String, Pair<String, String?>>()

    val sorted = events.sortedBy { it.timestampMs }
    var totalMs = 0L

    for (e in sorted) {
        val ms = e.playTimeMs.coerceAtLeast(0L)
        totalMs += ms
        val cleanThumb = e.thumbnailUrl?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAlbumId = e.albumId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanAlbumName = e.albumName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanArtistId = e.artistId?.trim()?.takeIf { it.isNotEmpty() }

        val sAcc = perSong.getOrPut(e.songId) {
            SongAcc(e.songId, e.title, e.artist, cleanArtistId, cleanThumb, cleanAlbumId, cleanAlbumName)
        }
        sAcc.ms += ms
        sAcc.plays++
        if (sAcc.thumb == null && cleanThumb != null) sAcc.thumb = cleanThumb
        if (sAcc.albumName == null && cleanAlbumName != null) sAcc.albumName = cleanAlbumName
        if (sAcc.albumId == null && cleanAlbumId != null) sAcc.albumId = cleanAlbumId
        if (sAcc.artistId == null && cleanArtistId != null) sAcc.artistId = cleanArtistId

        if (cleanAlbumName != null) {
            val albumKey = cleanAlbumId ?: cleanAlbumName.lowercase()
            val aAcc = perAlbum.getOrPut(albumKey) {
                AlbumAcc(albumKey, cleanAlbumName, e.artist, cleanThumb)
            }
            aAcc.ms += ms
            aAcc.plays++
            if (aAcc.cover == null && cleanThumb != null) aAcc.cover = cleanThumb
            if (e.timestampMs < aAcc.firstTimestampMs) aAcc.firstTimestampMs = e.timestampMs
        }

        val dt = Instant.ofEpochMilli(e.timestampMs).atZone(zoneId).toLocalDateTime()
        val day = dt.toLocalDate()
        weekday[dt.dayOfWeek.value - 1] += ms
        hour[dt.hour] += ms
        val bucketIdx = when (range) {
            is StatsRange.Week -> ChronoUnit.DAYS.between(range.startDate, day).toInt()
            is StatsRange.Month -> dt.dayOfMonth - 1
            is StatsRange.Year, StatsRange.AllTime -> dt.monthValue - 1
        }
        if (bucketIdx in buckets.indices) buckets[bucketIdx] += ms

        dayMs[day] = (dayMs[day] ?: 0L) + ms
        val dayCounts = daySongPlays.getOrPut(day) { HashMap() }
        dayCounts[e.songId] = (dayCounts[e.songId] ?: 0) + 1

        val artistKey = e.artist.trim().lowercase()
        if (artistKey.isNotEmpty()) {
            val mIdx = dt.monthValue - 1
            monthArtistMs[mIdx][artistKey] = (monthArtistMs[mIdx][artistKey] ?: 0L) + ms
            if (artistKey !in monthArtistDisplay) {
                monthArtistDisplay[artistKey] = e.artist.trim() to cleanThumb
            }
        }
    }

    val songOrder = compareByDescending<RecapSongStat> { it.plays }.thenByDescending { it.playTimeMs }
    val allSongs = perSong.values.map {
        RecapSongStat(
            songId = it.songId,
            title = it.title,
            artist = it.artist,
            artistId = it.artistId,
            thumbnailUrl = it.thumb,
            albumId = it.albumId,
            albumName = it.albumName,
            playTimeMs = it.ms,
            plays = it.plays
        )
    }.sortedWith(songOrder)
    val songsById = allSongs.associateBy { it.songId }

    // Merge artists case-insensitively by trimmed lowercase name
    class ArtistAcc(val id: String, var name: String, var thumb: String?) {
        var ms = 0L
        var plays = 0
        val songs = ArrayList<RecapSongStat>()
    }

    val perArtist = LinkedHashMap<String, ArtistAcc>()
    for (s in allSongs) {
        val trimmed = s.artist.trim()
        val key = trimmed.lowercase()
        if (key.isEmpty()) continue
        val acc = perArtist.getOrPut(key) {
            ArtistAcc(s.artistId ?: key, trimmed, null)
        }
        // Prefer mixed/capitalized display name over all-lowercase casing
        if (acc.name == key && trimmed != key) {
            acc.name = trimmed
        }
        acc.ms += s.playTimeMs
        acc.plays += s.plays
        acc.songs += s
        if (acc.thumb == null && s.thumbnailUrl != null) acc.thumb = s.thumbnailUrl
    }

    val topArtists = perArtist.values
        .sortedByDescending { it.ms }
        .take(MAX_TOP_ARTISTS)
        .map { a ->
            val top = a.songs.sortedWith(songOrder).firstOrNull()
            RecapArtistStat(
                id = a.id,
                name = a.name,
                thumbnailUrl = a.thumb ?: top?.thumbnailUrl,
                playTimeMs = a.ms,
                plays = a.plays,
                topSong = top
            )
        }

    val topAlbums = perAlbum.values
        .sortedWith(compareByDescending<AlbumAcc> { it.plays }.thenByDescending { it.ms })
        .map { a ->
            RecapAlbumStat(
                id = a.id,
                title = a.title,
                artist = a.artist,
                coverUrl = a.cover,
                playTimeMs = a.ms,
                plays = a.plays,
                firstPlayDate = Instant.ofEpochMilli(a.firstTimestampMs).atZone(zoneId).toLocalDate()
            )
        }

    val newSongs = allSongs.filter { it.songId !in playedBeforeIds }

    var repeat: RepeatDay? = null
    for ((day, counts) in daySongPlays) {
        for ((id, count) in counts) {
            if (count < 3 || count <= (repeat?.plays ?: 0)) continue
            val song = songsById[id] ?: continue
            repeat = RepeatDay(song, day, count)
        }
    }

    // Real streak, biggest day, and longest session (10-minute gap tolerance)
    val firstDay = if (range === StatsRange.AllTime) {
        dayMs.keys.minOrNull() ?: today
    } else {
        range.startDate
    }
    val lastDay = if (range === StatsRange.AllTime) {
        today
    } else {
        minOf(range.endExclusiveDate.minusDays(1), maxOf(today, firstDay))
    }
    val elapsedDays = (ChronoUnit.DAYS.between(firstDay, lastDay) + 1).toInt().coerceAtLeast(1)

    var runStreak = 0
    var bestStreak = 0
    var prevDay: LocalDate? = null
    for (day in dayMs.keys.sorted()) {
        runStreak = if (prevDay != null && day == prevDay.plusDays(1)) runStreak + 1 else 1
        if (runStreak > bestStreak) bestStreak = runStreak
        prevDay = day
    }

    var sessionMs = 0L
    var sessionStartMs = sorted.first().timestampMs
    var longestMs = 0L
    var longestStartMs = sessionStartMs
    for (i in sorted.indices) {
        val cur = sorted[i]
        if (i > 0) {
            val prev = sorted[i - 1]
            val gap = cur.timestampMs - prev.timestampMs
            if (gap > maxOf(prev.playTimeMs, cur.playTimeMs) + SESSION_GAP_MS) {
                sessionMs = 0L
                sessionStartMs = cur.timestampMs
            }
        }
        sessionMs += cur.playTimeMs.coerceAtLeast(0L)
        if (sessionMs > longestMs) {
            longestMs = sessionMs
            longestStartMs = sessionStartMs
        }
    }

    val biggestEntry = dayMs.maxByOrNull { it.value }
    val habits = ListeningHabits(
        activeDays = dayMs.count { it.value > 0L },
        elapsedDays = elapsedDays,
        longestStreak = bestStreak,
        biggestDay = biggestEntry?.key,
        biggestDayMs = biggestEntry?.value ?: 0L,
        longestSessionMs = longestMs,
        longestSessionStart = Instant.ofEpochMilli(longestStartMs).atZone(zoneId).toLocalDateTime()
    )

    // Artist monthly streak (>= 20 min/month, >= 2 consecutive months)
    val leaders = Array(12) { m ->
        monthArtistMs[m].maxByOrNull { it.value }?.takeIf { it.value >= STREAK_MONTH_MIN_MS }?.key
    }
    var bestKey: String? = null
    var bestStart = 0
    var bestLen = 0
    var m = 0
    while (m < 12) {
        val key = leaders[m]
        if (key == null) {
            m++
            continue
        }
        var end = m
        while (end + 1 < 12 && leaders[end + 1] == key) end++
        val len = end - m + 1
        if (len >= 2 && len >= bestLen) {
            bestKey = key
            bestStart = m
            bestLen = len
        }
        m = end + 1
    }
    val artistStreak = bestKey?.let { key ->
        val (name, thumb) = monthArtistDisplay[key] ?: (key to null)
        val merged = topArtists.firstOrNull { it.name.trim().lowercase() == key }
        RecapArtistStreak(
            name = merged?.name ?: name,
            thumbnailUrl = merged?.thumbnailUrl ?: thumb,
            firstMonth = bestStart + 1,
            lastMonth = bestStart + bestLen
        )
    }

    val peakHour = hour.indices.maxByOrNull { hour[it] }?.takeIf { hour[it] > 0L } ?: 12

    return RecapListeningStats(
        range = range,
        totalMs = totalMs,
        plays = sorted.size,
        songCount = perSong.size,
        artistCount = perArtist.size,
        albumCount = perAlbum.size,
        topSongs = allSongs.take(MAX_TOP_SONGS),
        topArtists = topArtists,
        topAlbums = topAlbums,
        weekdayMs = weekday.toList(),
        hourMs = hour.toList(),
        bucketMs = buckets.toList(),
        peakHour = peakHour,
        habits = habits,
        newSongs = newSongs.take(10),
        newSongCount = newSongs.size,
        newMs = newSongs.sumOf { it.playTimeMs },
        repeat = repeat,
        previousTotalMs = previousTotalMs,
        previousIsPartial = previousIsPartial,
        artistStreak = artistStreak
    )
}
