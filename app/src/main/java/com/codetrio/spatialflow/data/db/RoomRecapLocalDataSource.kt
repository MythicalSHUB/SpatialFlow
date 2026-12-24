package com.codetrio.spatialflow.data.db

import android.database.sqlite.SQLiteFullException
import com.codetrio.spatialflow.domain.error.DataError
import com.codetrio.spatialflow.domain.error.Result
import com.codetrio.spatialflow.domain.recap.RecapListeningStats
import com.codetrio.spatialflow.domain.recap.RecapLocalDataSource
import com.codetrio.spatialflow.domain.recap.RecapPlayEvent
import com.codetrio.spatialflow.domain.recap.StatsRange
import com.codetrio.spatialflow.domain.recap.aggregateRecapStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private const val SQLITE_IN_CHUNK_SIZE = 500

fun RecapEventRow.toDomainEvent(): RecapPlayEvent = RecapPlayEvent(
    songId = songId,
    title = title,
    artist = artist,
    albumId = albumId,
    albumName = albumName,
    artistId = artistId,
    thumbnailUrl = thumbnailUrl,
    timestampMs = timestamp,
    playTimeMs = playTimeMs
)

/**
 * Single-source Room implementation of [RecapLocalDataSource] (no `Impl` suffix per `android-data-layer`).
 * All DB queries execute on `Dispatchers.IO`; aggregation runs on `Dispatchers.Default` (ANR-safe).
 */
class RoomRecapLocalDataSource(
    private val dao: PlaylistDao,
    private val zoneId: ZoneId = ZoneId.systemDefault()
) : RecapLocalDataSource {

    override suspend fun loadStats(range: StatsRange): Result<RecapListeningStats, DataError.Local> =
        safeLocalCall {
            val fromMs = range.startEpochMs(zoneId)
            val toMs = range.endExclusiveEpochMs(zoneId)
            val rawRows = withContext(Dispatchers.IO) { dao.recapEvents(fromMs, toMs) }
            val ids = rawRows.mapTo(LinkedHashSet()) { it.songId }.toList()
            val playedBefore = if (fromMs > 0L && ids.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    ids.chunked(SQLITE_IN_CHUNK_SIZE)
                        .flatMapTo(HashSet()) { chunk -> dao.songsPlayedBefore(chunk, fromMs) }
                }
            } else {
                emptySet()
            }

            val today = LocalDate.now(zoneId)
            val prevRange = range.previous()
            val isRunning = !today.isBefore(range.startDate) && today.isBefore(range.endExclusiveDate)
            val previousTotalMs = if (prevRange != null) {
                val prevStartMs = prevRange.startEpochMs(zoneId)
                val prevEndMs = if (isRunning) {
                    val elapsedDays = ChronoUnit.DAYS.between(range.startDate, today) + 1
                    minOf(prevRange.startDate.plusDays(elapsedDays), range.startDate)
                        .atStartOfDay(zoneId).toInstant().toEpochMilli()
                } else {
                    fromMs
                }
                withContext(Dispatchers.IO) {
                    dao.listeningTotal(prevStartMs, prevEndMs).takeIf { it > 0L }
                }
            } else {
                null
            }

            withContext(Dispatchers.Default) {
                val events = rawRows.map { it.toDomainEvent() }
                aggregateRecapStats(
                    range = range,
                    events = events,
                    playedBeforeIds = playedBefore,
                    previousTotalMs = previousTotalMs,
                    previousIsPartial = isRunning && previousTotalMs != null,
                    today = today,
                    zoneId = zoneId
                )
            }
        }

    override suspend fun firstPlayDate(): Result<LocalDate?, DataError.Local> = safeLocalCall {
        withContext(Dispatchers.IO) {
            dao.firstEventTimestamp()?.let {
                Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
            }
        }
    }

    override suspend fun firstPlayDateForArtist(artistName: String): Result<LocalDate?, DataError.Local> =
        safeLocalCall {
            val key = artistName.trim().lowercase()
            if (key.isEmpty()) return@safeLocalCall null
            withContext(Dispatchers.IO) {
                dao.firstEventTimestampForArtist(key)?.let {
                    Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
                }
            }
        }

    private inline fun <T> safeLocalCall(block: () -> T): Result<T, DataError.Local> = try {
        Result.Success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: SQLiteFullException) {
        Result.Error(DataError.Local.DISK_FULL)
    } catch (_: Exception) {
        Result.Error(DataError.Local.UNKNOWN)
    }
}
