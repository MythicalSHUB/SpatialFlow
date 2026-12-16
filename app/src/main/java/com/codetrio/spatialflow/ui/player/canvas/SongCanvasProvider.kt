package com.codetrio.spatialflow.ui.player.canvas

import android.content.Context
import com.codetrio.spatialflow.SpatialFlowApplication
import com.codetrio.spatialflow.data.spotify.SpotifyClient
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Orchestrates canvas motion artwork across Spotify and Apple Music providers.
 *
 * Fallback order is configured by user preference (`canvas_provider_order` in AppSettings),
 * defaulting to:
 * 1. If Spotify is authenticated: Spotify Canvaz -> Apple Music Motion Artwork
 * 2. If Spotify is unauthenticated: Apple Music Motion Artwork -> Spotify Canvaz
 *
 * Thread-safe in-memory TTL cache (60 s) avoids duplicate network calls for the same track.
 */
internal object SongCanvasProvider {

    private data class CacheEntry(val value: CanvasArtwork?, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private const val TTL_MS = 60_000L

    fun clearCache() {
        cache.clear()
    }

    internal fun isValidMuzoVideoId(videoId: String?): Boolean =
        !videoId.isNullOrBlank() && !videoId.all { it.isDigit() }

    internal fun buildCacheKey(
        prefix: String,
        vararg parts: String,
        muzoActive: Boolean = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.hasKey() &&
            com.codetrio.spatialflow.data.muzo.MuzoAccountManager.canvasEnabled.value,
    ): String {
        val normalized = parts.joinToString("|") { it.trim().lowercase(Locale.ROOT) }
        return "$prefix|$normalized|muzo=$muzoActive"
    }

    private fun cacheKey(prefix: String, vararg parts: String): String =
        buildCacheKey(prefix, *parts)

    private val ALL_PROVIDERS = listOf("spotify", "apple_music")

    private suspend fun getPreferredCanvasOrder(): List<String> {
        val context = runCatching { SpatialFlowApplication.instance }.getOrNull()
        if (context != null) {
            val prefs = context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
            val orderRaw = prefs.getString("canvas_provider_order", null)
            if (!orderRaw.isNullOrBlank()) {
                val list = orderRaw.split(",").map { it.trim() }.filter { it in ALL_PROVIDERS }
                if (list.isNotEmpty()) {
                    return (list + ALL_PROVIDERS).distinct()
                }
            }
        }
        val isSpotifyAuthenticated = !SpotifyClient.getEffectiveToken().isNullOrBlank()
        return if (isSpotifyAuthenticated) {
            listOf("spotify", "apple_music")
        } else {
            listOf("apple_music", "spotify")
        }
    }

    private fun CanvasArtwork?.hasValidVideo(): Boolean =
        this != null && (!animated.isNullOrBlank() || !videoUrl.isNullOrBlank() ||
            !animatedVertical.isNullOrBlank() || !videoUrlVertical.isNullOrBlank())

    suspend fun getBySongArtist(
        song: String,
        artist: String,
        videoId: String? = null,
        storefront: String = "us",
    ): CanvasArtwork? {
        val order = getPreferredCanvasOrder()
        val muzoActive = com.codetrio.spatialflow.data.muzo.MuzoAccountManager.hasKey() &&
            com.codetrio.spatialflow.data.muzo.MuzoAccountManager.canvasEnabled.value
        val key = buildCacheKey("sa", song, artist, storefront, videoId ?: "", order.joinToString(","), muzoActive = muzoActive)
        cache[key]?.let { entry ->
            if (entry.expiresAtMs > System.currentTimeMillis()) return entry.value
            cache.remove(key)
        }

        // Muzo Data API 9:16 Canvas resolution for genuine online YouTube video IDs
        if (muzoActive && isValidMuzoVideoId(videoId)) {
            try {
                val muzoCanvas = com.codetrio.spatialflow.data.muzo.MuzoApiClient.resolveCanvas(videoId!!)
                if (muzoCanvas != null && muzoCanvas.hasCanvas) {
                    val candidateUrls = buildList {
                        muzoCanvas.canvasUrls.forEach { if (it.isNotBlank()) add(it) }
                        if (muzoCanvas.canvasUrl.isNotBlank()) add(muzoCanvas.canvasUrl)
                    }.distinct()

                    val workingUrl = candidateUrls.firstOrNull()

                    if (!workingUrl.isNullOrBlank()) {
                        val fallback = candidateUrls.firstOrNull { it != workingUrl }
                        val artwork = CanvasArtwork(
                            name = song,
                            artist = artist,
                            videoUrl = fallback ?: workingUrl,
                            videoUrlVertical = workingUrl,
                            animated = fallback ?: workingUrl,
                            animatedVertical = workingUrl
                        )
                        cache[key] = CacheEntry(value = artwork, expiresAtMs = System.currentTimeMillis() + TTL_MS)
                        return artwork
                    }
                }
            } catch (_: Exception) {}
        }

        var value: CanvasArtwork? = null
        for (provider in order) {
            val result = when (provider) {
                "spotify" -> SpotifyCanvasProvider.getBySongArtist(song, artist, videoId)
                "apple_music" -> AppleMusicCanvasProvider.getBySongArtist(song, artist, null, storefront)
                else -> null
            }
            if (result.hasValidVideo()) {
                value = result
                break
            }
        }

        cache[key] = CacheEntry(value = value, expiresAtMs = System.currentTimeMillis() + TTL_MS)
        return value
    }

    suspend fun getByAlbumId(albumId: String, storefront: String = "us"): CanvasArtwork? {
        val key = cacheKey("id", albumId, storefront)
        cache[key]?.let { entry ->
            if (entry.expiresAtMs > System.currentTimeMillis()) return entry.value
            cache.remove(key)
        }

        val value = AppleMusicCanvasProvider.getByAlbumId(albumId, storefront)
        cache[key] = CacheEntry(value = value, expiresAtMs = System.currentTimeMillis() + TTL_MS)
        return value
    }

    suspend fun getByAlbumUrl(url: String): CanvasArtwork? {
        val key = cacheKey("url", url)
        cache[key]?.let { entry ->
            if (entry.expiresAtMs > System.currentTimeMillis()) return entry.value
            cache.remove(key)
        }

        val value = parseAppleMusicAlbumUrl(url)?.let { (albumId, storefront) ->
            AppleMusicCanvasProvider.getByAlbumId(albumId, storefront)
        }

        cache[key] = CacheEntry(value = value, expiresAtMs = System.currentTimeMillis() + TTL_MS)
        return value
    }

    private fun parseAppleMusicAlbumUrl(url: String): Pair<String, String>? {
        if (!url.contains("music.apple.com")) return null
        val albumPart = url.substringAfter("/album/", "").substringBefore("?")
        val albumId = albumPart.substringAfterLast("/", "")
        if (albumId.isBlank() || !albumId.all { it.isDigit() }) return null
        val storefront = url.substringAfter("music.apple.com/").substringBefore("/")
        if (storefront.isBlank()) return null
        return albumId to storefront
    }
}
