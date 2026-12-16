package com.codetrio.spatialflow.telegram

import androidx.collection.LruCache

/**
 * Thread-safe in-memory registry that stores authoritative TelegramTrack metadata.
 * Used by AudioPlaybackService to look up bit depth, exact file size in bytes, and
 * the authoritative format tag (e.g. "FLAC • Lossless • 928 kbps") when streaming
 * telegram:// URIs, ensuring Now Playing matches search results bit-for-bit.
 */
object TelegramTrackRegistry {
    private val uriCache = LruCache<String, TelegramTrack>(300)
    private val idCache = LruCache<Long, TelegramTrack>(300)

    @Synchronized
    fun register(track: TelegramTrack) {
        uriCache.put(track.mediaId, track)
        val stableId = track.chatId * 31L + track.messageId
        idCache.put(stableId, track)
        idCache.put(track.messageId, track)
    }

    @Synchronized
    fun getByMediaId(mediaId: String): TelegramTrack? {
        return uriCache.get(mediaId)
    }

    @Synchronized
    fun getById(id: Long): TelegramTrack? {
        return idCache.get(id)
    }

    @Synchronized
    fun find(uriOrId: String): TelegramTrack? {
        uriCache.get(uriOrId)?.let { return it }
        val longVal = uriOrId.toLongOrNull()
        if (longVal != null) {
            idCache.get(longVal)?.let { return it }
        }
        val decoded = TelegramMediaId.decode(uriOrId)
        if (decoded != null) {
            val key = decoded.chatId * 31L + decoded.messageId
            idCache.get(key)?.let { return it }
        }
        return null
    }
}
