package com.codetrio.spatialflow.telegram

import android.net.Uri
import com.codetrio.spatialflow.model.SongItem

fun TelegramTrack.toSongItem(channelTitle: String? = null): SongItem {
    TelegramTrackRegistry.register(this)
    val metadata = lookupMetadata
    val stableId = (chatId * 31 + messageId)
    val song = SongItem(
        id = stableId,
        title = metadata.title,
        artist = metadata.artist ?: channelTitle ?: "Telegram",
        albumId = chatId,
        path = null,
        duration = durationSeconds * 1000L,
        dateAdded = dateSeconds.toLong() * 1000L,
        data = mediaId,
    )
    song.contentUri = Uri.parse(mediaId)
    song.albumName = channelTitle ?: "Telegram"

    val hqPath = TelegramClient.getCachedThumbnailPath(thumbnailFileId)
    val artworkUrl = if (!hqPath.isNullOrBlank()) {
        "file://$hqPath"
    } else {
        TelegramClient.cacheArtwork(
            uniqueKey = fileUniqueId.ifEmpty { "$chatId-$messageId" },
            data = albumCoverMinithumbnail,
        )
    }
    song.thumbnailUrl = artworkUrl
    return song
}

fun TelegramTrack.toFormatTag(): String {
    val extension = fileExtension(fileName).uppercase()
    val averageBitrateKbps = if (durationSeconds > 0 && sizeBytes > 0) {
        (sizeBytes * 8 / durationSeconds / 1000).toInt().coerceAtLeast(0)
    } else 0

    return when {
        isLossless -> {
            if (averageBitrateKbps > 0) "$extension • Lossless • $averageBitrateKbps kbps"
            else "$extension • Lossless"
        }
        averageBitrateKbps > 0 -> "$extension • $averageBitrateKbps kbps"
        else -> extension
    }
}
