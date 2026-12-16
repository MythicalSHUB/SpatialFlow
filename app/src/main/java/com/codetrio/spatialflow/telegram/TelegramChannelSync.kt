package com.codetrio.spatialflow.telegram

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.data.db.MusicDatabase
import com.codetrio.spatialflow.data.db.PlaylistEntity
import com.codetrio.spatialflow.data.db.PlaylistSongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

object TelegramChannelSync {
    private const val TAG = "TelegramChannelSync"
    private const val PAGE_FETCH_LIMIT = 100
    private const val READY_TIMEOUT_MS = 15_000L
    private const val READY_POLL_INTERVAL_MS = 500L
    private const val FETCH_RETRY_COUNT = 5
    private const val FETCH_RETRY_DELAY_MS = 600L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = mutableSetOf<Long>()
    private val inFlightLock = Mutex()

    fun playlistId(chatId: Long): Long = abs(chatId) % 1_000_000_000L

    suspend fun ensurePlaylist(
        context: Context,
        chatId: Long,
        title: String,
        artworkUrl: String? = null,
    ): Long {
        val db = MusicDatabase.getDatabase(context)
        val dao = db.playlistDao()
        val id = playlistId(chatId)
        val existing = dao.getPlaylistById(id)
        if (existing == null) {
            dao.insertPlaylist(
                PlaylistEntity(
                    id = id,
                    title = title.ifBlank { "Telegram Channel" },
                    createdAt = System.currentTimeMillis(),
                    thumbnailUrl = artworkUrl,
                ),
            )
        }
        return id
    }

    fun syncAsync(
        context: Context,
        chatId: Long,
        title: String,
        losslessOnly: Boolean = false,
    ) {
        scope.launch {
            val started = inFlightLock.withLock {
                if (chatId in inFlight) false else inFlight.add(chatId)
            }
            if (!started) return@launch
            try {
                sync(context, chatId, title, losslessOnly)
            } catch (e: Exception) {
                Log.w(TAG, "Sync failed for chat $chatId", e)
            } finally {
                inFlightLock.withLock { inFlight.remove(chatId) }
            }
        }
    }

    private suspend fun sync(
        context: Context,
        chatId: Long,
        title: String,
        losslessOnly: Boolean,
    ) {
        val ready = withTimeoutOrNull(READY_TIMEOUT_MS) {
            while (!TelegramClient.isReady) {
                delay(READY_POLL_INTERVAL_MS)
            }
            true
        } ?: false
        if (!ready) {
            Log.w(TAG, "sync($chatId): TelegramClient did not reach Ready within timeout")
            return
        }

        val targetPlaylistId = ensurePlaylist(context, chatId, title)
        TelegramClient.openChat(chatId)
        TelegramClient.primeChatHistory(chatId)

        val db = MusicDatabase.getDatabase(context)
        val dao = db.playlistDao()
        val insertedUniqueIds = mutableSetOf<String>()
        var currentPosition = 0

        val filters = listOf(TelegramMessageFilter.AUDIO, TelegramMessageFilter.DOCUMENT)
        for (filter in filters) {
            var fromMessageId = 0L
            var emptyRounds = 0

            while (true) {
                val page = fetchWithRetry(chatId, fromMessageId, filter) ?: break
                if (page.tracks.isEmpty()) {
                    if (fromMessageId == 0L && emptyRounds < 3) {
                        emptyRounds++
                        delay(FETCH_RETRY_DELAY_MS)
                        continue
                    }
                    break
                }
                emptyRounds = 0

                val candidates = if (losslessOnly) page.tracks.filter { it.isLossless } else page.tracks
                val toInsert = mutableListOf<PlaylistSongEntity>()
                for (track in candidates) {
                    val key = track.fileUniqueId.ifEmpty { "${track.chatId}:${track.messageId}" }
                    if (insertedUniqueIds.add(key)) {
                        val meta = track.lookupMetadata
                        val hqPath = TelegramClient.getCachedThumbnailPath(track.thumbnailFileId)
                        val artwork = if (!hqPath.isNullOrBlank()) {
                            "file://$hqPath"
                        } else {
                            TelegramClient.cacheArtwork(
                                uniqueKey = track.fileUniqueId.ifEmpty { "${track.chatId}-${track.messageId}" },
                                data = track.albumCoverMinithumbnail,
                            )
                        }
                        toInsert.add(
                            PlaylistSongEntity(
                                playlistId = targetPlaylistId,
                                songId = track.mediaId,
                                title = meta.title,
                                artist = meta.artist ?: title,
                                album = title,
                                duration = track.durationSeconds * 1000L,
                                thumbnailUrl = artwork,
                                position = currentPosition++,
                                addedAt = track.dateSeconds.toLong() * 1000L,
                            ),
                        )
                    }
                }

                if (toInsert.isNotEmpty()) {
                    dao.insertPlaylistSongs(toInsert)
                }

                if (page.nextFromMessageId == 0L || page.nextFromMessageId == fromMessageId) {
                    break
                }
                fromMessageId = page.nextFromMessageId
            }
        }
        Log.i(TAG, "sync($chatId): finished. Inserted $currentPosition tracks into playlist $targetPlaylistId")
    }

    private suspend fun fetchWithRetry(
        chatId: Long,
        fromMessageId: Long,
        filter: TelegramMessageFilter,
    ): TelegramAudioPage? {
        repeat(FETCH_RETRY_COUNT) { attempt ->
            val result = runCatching {
                TelegramClient.fetchAudioPage(
                    chatId = chatId,
                    fromMessageId = fromMessageId,
                    limit = PAGE_FETCH_LIMIT,
                    filter = filter,
                )
            }.getOrNull()
            if (result != null) return result
            delay(FETCH_RETRY_DELAY_MS * (attempt + 1))
        }
        return null
    }
}
