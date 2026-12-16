package com.codetrio.spatialflow.model

import androidx.compose.runtime.Stable
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File
import java.io.Serializable
import androidx.core.net.toUri

@Stable
data class SongItem(
    @JvmField val id: Long,
    @JvmField val title: String,
    @JvmField val artist: String,
    @JvmField val albumId: Long,
    @JvmField val path: String?,
    @JvmField val duration: Long,
    @JvmField val dateAdded: Long,
    @JvmField val data: String?
) : Serializable {

    @JvmField var thumbnailUrl: String? = null
    @JvmField var animatedThumbnailUrl: String? = null
    @JvmField var albumName: String? = null
    @JvmField var videoId: String? = null
    @JvmField var artistId: String? = null
    @JvmField var lufs: Float? = null
    @JvmField var isExplicit: Boolean = false
    @JvmField var hasDolbyAtmos: Boolean = false
    @JvmField var atmosMimeType: String? = null
    @JvmField var atmosStreamUri: String? = null
    @JvmField var musicVideoType: String? = null
    @JvmField var isVideo: Boolean = false
    @JvmField var thumbnailRatio: Float? = null

    val isRealMusicVideo: Boolean
        get() {
            if (videoId.isNullOrBlank()) return false
            if (musicVideoType == "MUSIC_VIDEO_TYPE_OMV" || musicVideoType == "MUSIC_VIDEO_TYPE_UGC") return true
            return isVideo
        }

    val hasRealVideo: Boolean
        get() {
            val vid = videoId
            if (vid.isNullOrBlank()) return false
            val currentPath = path
            // Exclude purely offline local storage files that don't have an online video ID or stream
            if (currentPath != null && !currentPath.startsWith("http") && !currentPath.startsWith("content://")) {
                if (id > 0 && (currentPath.startsWith("/storage") || currentPath.startsWith("/data"))) {
                    return false
                }
            }
            return true
        }

    private var uriString: String? = null

    var contentUri: Uri
        get() = uriString?.toUri() ?: "content://media/external/audio/media/$id".toUri()
        set(value) {
            uriString = value.toString()
        }

    fun cloneWithAnimatedUrl(url: String): SongItem {
        return SongItem(id, title, artist, albumId, path, duration, dateAdded, data).also {
            it.thumbnailUrl = this.thumbnailUrl
            it.animatedThumbnailUrl = url
            it.videoId = this.videoId
            it.artistId = this.artistId
            it.lufs = this.lufs
            it.isExplicit = this.isExplicit
            it.uriString = this.uriString
            it.hasDolbyAtmos = this.hasDolbyAtmos
            it.atmosMimeType = this.atmosMimeType
            it.atmosStreamUri = this.atmosStreamUri
            it.musicVideoType = this.musicVideoType
            it.isVideo = this.isVideo
            it.thumbnailRatio = this.thumbnailRatio
        }
    }

    // Main constructor with automatic cleaning fallbacks
    constructor(
        id: Long,
        rawTitle: String?,
        rawArtist: String?,
        albumId: Long,
        path: String?,
        duration: Long,
        dateAdded: Long
    ) : this(
        id,
        cleanTitle(rawTitle, path),
        cleanArtist(rawArtist, path),
        albumId,
        path,
        duration,
        dateAdded,
        path
    )

    // Secondary constructor without duration for backwards compatibility
    constructor(id: Long, title: String?, artist: String?, albumId: Long, path: String?, dateAdded: Long) : 
        this(id, title, artist, albumId, path, 0, dateAdded)

    fun getAlbumArtUri(): Uri? {
        if (!thumbnailUrl.isNullOrEmpty() && (thumbnailUrl!!.startsWith("http://") || thumbnailUrl!!.startsWith("https://"))) {
            return enhanceThumbnailUrl(thumbnailUrl!!).toUri()
        }
        if (!videoId.isNullOrEmpty()) {
            return "https://img.youtube.com/vi/$videoId/hqdefault.jpg".toUri()
        }
        val isLocalFile = path != null && !path.startsWith("http")
        if (isLocalFile && id > 0) {
            return contentUri
        }
        if (path != null && !path.startsWith("http")) {
            return Uri.fromFile(File(path))
        }
        if (!thumbnailUrl.isNullOrEmpty()) {
            return thumbnailUrl!!.toUri()
        }
        return if (uriString != null || (id > 0 && isLocalFile)) contentUri else null
    }

    fun getEmbeddedPicture(context: android.content.Context): ByteArray? {
        val currentPath = path ?: return null
        if (currentPath.startsWith("http")) return null
        val mmr = android.media.MediaMetadataRetriever()
        try {
            context.contentResolver.openFileDescriptor(contentUri, "r")?.use { pfd ->
                mmr.setDataSource(pfd.fileDescriptor)
                return mmr.embeddedPicture
            }
        } catch (_: Exception) {
        } finally {
            try {
                mmr.release()
            } catch (_: Exception) {}
        }
        return null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false
        val songItem = other as SongItem
        return id == songItem.id
    }

    override fun hashCode(): Int {
        return id.hashCode()
    }

    companion object {
        private fun cleanTitle(rawTitle: String?, path: String?): String {
            var cleanTitle = rawTitle ?: "Unknown Title"
            if (cleanTitle.trim().isEmpty() || cleanTitle.equals("<unknown>", ignoreCase = true)) {
                cleanTitle = "Unknown Title"
            }
            if (path != null && cleanTitle == "Unknown Title") {
                try {
                    var fileName = File(path).name
                    if (fileName.lowercase().endsWith(".mp3")) {
                        fileName = fileName.substring(0, fileName.length - 4)
                    } else if (fileName.lowercase().endsWith(".m4a")) {
                        fileName = fileName.substring(0, fileName.length - 4)
                    } else if (fileName.lowercase().endsWith(".opus")) {
                        fileName = fileName.substring(0, fileName.length - 5)
                    }
                    if (fileName.contains(" - ")) {
                        val parts = fileName.split(" - ", limit = 2)
                        cleanTitle = parts[0].trim()
                    } else {
                        cleanTitle = fileName.trim()
                    }
                } catch (_: Exception) {}
            }
            return cleanTitle
        }

        private fun cleanArtist(rawArtist: String?, path: String?): String {
            var cleanArtist = rawArtist ?: "Unknown Artist"
            if (cleanArtist.trim().isEmpty() || cleanArtist.equals("<unknown>", ignoreCase = true)) {
                cleanArtist = "Unknown Artist"
            }
            if (path != null && cleanArtist == "Unknown Artist") {
                try {
                    var fileName = File(path).name
                    if (fileName.lowercase().endsWith(".mp3")) {
                        fileName = fileName.substring(0, fileName.length - 4)
                    } else if (fileName.lowercase().endsWith(".m4a")) {
                        fileName = fileName.substring(0, fileName.length - 4)
                    } else if (fileName.lowercase().endsWith(".opus")) {
                        fileName = fileName.substring(0, fileName.length - 5)
                    }
                    if (fileName.contains(" - ")) {
                        val parts = fileName.split(" - ", limit = 2)
                        cleanArtist = parts[1].trim()
                    }
                } catch (_: Exception) {}
            }
            return cleanArtist
        }

        @JvmStatic
        @JvmOverloads
        fun createOnlineSong(
            videoId: String?,
            title: String?,
            artist: String?,
            streamUrl: String?,
            durationMs: Long,
            thumbnailUrl: String?,
            artistId: String? = null,
            animatedThumbnailUrl: String? = null,
            isExplicit: Boolean = false,
            musicVideoType: String? = null,
            isVideo: Boolean = false,
            thumbnailRatio: Float? = null
        ): SongItem {
            val id = videoId?.hashCode()?.toLong() ?: (streamUrl?.hashCode()?.toLong() ?: System.currentTimeMillis())
            val song = SongItem(id, title ?: "Unknown Title", artist ?: "Unknown Artist", -1, streamUrl, durationMs, System.currentTimeMillis())
            song.contentUri = (streamUrl ?: "").toUri()
            song.thumbnailUrl = thumbnailUrl?.let { enhanceThumbnailUrl(it) }
            song.animatedThumbnailUrl = animatedThumbnailUrl
            song.videoId = videoId
            song.artistId = artistId
            song.isExplicit = isExplicit
            song.musicVideoType = musicVideoType
            song.isVideo = isVideo
            song.thumbnailRatio = thumbnailRatio
            return song
        }

        @JvmStatic
        fun enhanceThumbnailUrl(url: String): String {
            if (url.isEmpty()) return url
            
            // Handle googleusercontent/ggpht dynamic image sizing parameters
            if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
                val regex = "(=[ws]\\d+.*)$".toRegex()
                return if (regex.containsMatchIn(url)) {
                    url.replace(regex, "=w1000-h1000-l90-rj")
                } else {
                    "$url=w1000-h1000-l90-rj"
                }
            }
            
            // Handle standard YouTube video thumbnails (fall back safely to hqdefault)
            if (url.contains("ytimg.com") || url.contains("youtube.com/vi/")) {
                if (url.contains("/default.jpg") || url.contains("/mqdefault.jpg") || url.contains("/hqdefault.jpg")) {
                    return url.replace(Regex("/(default|mqdefault)\\.jpg$"), "/hqdefault.jpg")
                }
            }
            
            return url
        }
    }
}

fun SongItem.toPlaylistSongEntity(playlistId: Long, position: Int = 0): com.codetrio.spatialflow.data.db.PlaylistSongEntity {
    return com.codetrio.spatialflow.data.db.PlaylistSongEntity(
        playlistId = playlistId,
        songId = this.videoId ?: this.id.toString(),
        title = this.title,
        artist = this.artist,
        album = "",
        duration = this.duration,
        thumbnailUrl = this.thumbnailUrl ?: this.path,
        addedAt = System.currentTimeMillis(),
        position = position,
        lufs = this.lufs,
        isExplicit = this.isExplicit
    )
}

fun com.codetrio.spatialflow.data.db.PlaylistSongEntity.toSongItem(): SongItem {
    return if (this.songId.toLongOrNull() != null && (this.thumbnailUrl == null || !this.thumbnailUrl.startsWith("http"))) {
        // Local device song
        val localId = this.songId.toLong()
        SongItem(
            localId,
            this.title,
            this.artist,
            -1L, // albumId
            this.thumbnailUrl, // path is stored in thumbnailUrl
            this.duration,
            this.addedAt
        ).apply {
            this.lufs = this@toSongItem.lufs
            this.isExplicit = this@toSongItem.isExplicit
        }
    } else {
        // Online YouTube Music song
        SongItem.createOnlineSong(
            videoId = this.songId,
            title = this.title,
            artist = this.artist,
            streamUrl = null,
            durationMs = this.duration,
            thumbnailUrl = this.thumbnailUrl,
            isExplicit = this@toSongItem.isExplicit
        ).apply {
            this.lufs = this@toSongItem.lufs
        }
    }
}
