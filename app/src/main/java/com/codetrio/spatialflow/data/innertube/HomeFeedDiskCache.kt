package com.codetrio.spatialflow.data.innertube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight disk cache for the Home/Explore feed.
 * Enables instant UI hydration on cold start before network refresh completes.
 */
object HomeFeedDiskCache {
    private const val TAG = "HomeFeedDiskCache"
    private const val CACHE_VERSION = 1

    data class CachedHomeFeed(
        val sections: List<HomeSection>,
        val moods: List<String>,
        val savedAtMs: Long
    )

    private fun cacheFile(context: Context, region: String): File {
        val safeRegion = region.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "default" }
        return File(context.cacheDir, "home_feed_v${CACHE_VERSION}_$safeRegion.json")
    }

    suspend fun load(context: Context, region: String): CachedHomeFeed? = withContext(Dispatchers.IO) {
        try {
            val file = cacheFile(context, region)
            if (!file.exists()) return@withContext null
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val savedAt = root.optLong("savedAtMs", 0L)
            val moodsArr = root.optJSONArray("moods") ?: JSONArray()
            val moods = List(moodsArr.length()) { moodsArr.optString(it) }.filter { it.isNotBlank() }
            val secArr = root.optJSONArray("sections") ?: JSONArray()
            val sections = buildList {
                for (i in 0 until secArr.length()) {
                    parseSection(secArr.optJSONObject(i))?.let { add(it) }
                }
            }
            if (sections.isEmpty()) null else CachedHomeFeed(sections, moods, savedAt)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read home feed cache: ${e.message}")
            null
        }
    }

    suspend fun save(
        context: Context,
        region: String,
        sections: List<HomeSection>,
        moods: List<String>
    ) = withContext(Dispatchers.IO) {
        if (sections.isEmpty()) return@withContext
        try {
            val root = JSONObject().apply {
                put("savedAtMs", System.currentTimeMillis())
                put("moods", JSONArray(moods))
                put("sections", JSONArray().apply {
                    sections.forEach { put(serializeSection(it)) }
                })
            }
            val target = cacheFile(context, region)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
            val cutoffMs = System.currentTimeMillis() - (7L * 24 * 60 * 60 * 1000L)
            target.parentFile?.listFiles { f ->
                f.name.startsWith("home_feed_v") && f.name.endsWith(".json") && f.name != target.name &&
                    (!f.name.startsWith("home_feed_v${CACHE_VERSION}_") || f.lastModified() < cutoffMs)
            }?.forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write home feed cache: ${e.message}")
        }
    }

    private fun serializeSection(sec: HomeSection): JSONObject = JSONObject().apply {
        put("title", sec.title)
        put("browseEndpoint", sec.browseEndpoint)
        put("params", sec.params)
        put("items", JSONArray().apply {
            sec.items.forEach { serializeItem(it)?.let { obj -> put(obj) } }
        })
    }

    private fun serializeItem(item: SearchItem): JSONObject? = when (item) {
        is SearchItem.Song -> JSONObject().apply {
            put("type", "song")
            put("badge", item.badge)
            put("typeText", item.typeText)
            put("song", serializeSong(item.song))
        }
        is SearchItem.Album -> JSONObject().apply {
            put("type", "album")
            put("badge", item.badge)
            put("album", serializeAlbum(item.album))
        }
        is SearchItem.Artist -> JSONObject().apply {
            put("type", "artist")
            put("artist", serializeArtist(item.artist))
        }
        is SearchItem.Playlist -> JSONObject().apply {
            put("type", "playlist")
            put("badge", item.badge)
            put("playlist", serializePlaylist(item.playlist))
        }
        is SearchItem.Header -> JSONObject().apply {
            put("type", "header")
            put("title", item.title)
        }
        is SearchItem.TopResult -> JSONObject().apply {
            put("type", "top")
            put("title", item.title)
            put("subtitle", item.subtitle)
            put("itemType", item.itemType)
            put("thumbnailUrl", item.thumbnailUrl)
            item.song?.let { put("song", serializeSong(it)) }
            item.album?.let { put("album", serializeAlbum(it)) }
            item.artist?.let { put("artist", serializeArtist(it)) }
            item.playlist?.let { put("playlist", serializePlaylist(it)) }
        }
    }

    private fun serializeSong(s: OnlineSong) = JSONObject().apply {
        put("videoId", s.videoId)
        put("title", s.title)
        put("artist", s.artist)
        put("albumName", s.albumName)
        put("albumId", s.albumId)
        put("artistId", s.artistId)
        put("duration", s.duration)
        put("durationMs", s.durationMs)
        put("thumbnailUrl", s.thumbnailUrl)
        put("animatedThumbnailUrl", s.animatedThumbnailUrl)
        put("isExplicit", s.isExplicit)
        put("isVideo", s.isVideo)
        if (s.thumbnailRatio != null) put("thumbnailRatio", s.thumbnailRatio.toDouble())
        put("musicVideoType", s.musicVideoType)
    }

    private fun serializeAlbum(a: OnlineAlbum) = JSONObject().apply {
        put("browseId", a.browseId)
        put("playlistId", a.playlistId)
        put("title", a.title)
        put("year", a.year)
        put("thumbnailUrl", a.thumbnailUrl)
        put("songCount", a.songCount)
        put("artists", JSONArray().apply {
            a.artists.forEach { ref ->
                put(JSONObject().apply {
                    put("name", ref.name)
                    put("id", ref.id)
                })
            }
        })
    }

    private fun serializeArtist(a: OnlineArtist) = JSONObject().apply {
        put("browseId", a.browseId)
        put("title", a.title)
        put("thumbnailUrl", a.thumbnailUrl)
        put("subscriberCount", a.subscriberCount)
        put("shuffleEndpoint", a.shuffleEndpoint)
        put("radioEndpoint", a.radioEndpoint)
        put("isSubscribed", a.isSubscribed)
    }

    private fun serializePlaylist(p: OnlinePlaylist) = JSONObject().apply {
        put("playlistId", p.playlistId)
        put("title", p.title)
        put("songCount", p.songCount)
        put("thumbnailUrl", p.thumbnailUrl)
        if (p.color != null) put("color", p.color)
        p.author?.let { ref ->
            put("author", JSONObject().apply {
                put("name", ref.name)
                put("id", ref.id)
            })
        }
    }

    private fun JSONObject.optStr(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotEmpty() } else null

    private fun parseSection(obj: JSONObject?): HomeSection? {
        if (obj == null) return null
        val title = obj.optString("title", "")
        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
        val items = buildList {
            for (i in 0 until itemsArr.length()) {
                parseItem(itemsArr.optJSONObject(i))?.let { add(it) }
            }
        }
        if (items.isEmpty()) return null
        return HomeSection(
            title = title,
            items = items,
            browseEndpoint = obj.optStr("browseEndpoint"),
            params = obj.optStr("params")
        )
    }

    private fun parseItem(obj: JSONObject?): SearchItem? {
        if (obj == null) return null
        return when (obj.optString("type")) {
            "song" -> parseSong(obj.optJSONObject("song"))?.let {
                SearchItem.Song(it, obj.optStr("badge"), obj.optStr("typeText"))
            }
            "album" -> parseAlbum(obj.optJSONObject("album"))?.let {
                SearchItem.Album(it, obj.optStr("badge"))
            }
            "artist" -> parseArtist(obj.optJSONObject("artist"))?.let {
                SearchItem.Artist(it)
            }
            "playlist" -> parsePlaylist(obj.optJSONObject("playlist"))?.let {
                SearchItem.Playlist(it, obj.optStr("badge"))
            }
            "header" -> SearchItem.Header(obj.optString("title", ""))
            "top" -> SearchItem.TopResult(
                title = obj.optString("title", ""),
                subtitle = obj.optString("subtitle", ""),
                itemType = obj.optString("itemType", ""),
                thumbnailUrl = obj.optStr("thumbnailUrl"),
                song = parseSong(obj.optJSONObject("song")),
                album = parseAlbum(obj.optJSONObject("album")),
                artist = parseArtist(obj.optJSONObject("artist")),
                playlist = parsePlaylist(obj.optJSONObject("playlist"))
            )
            else -> null
        }
    }

    private fun parseSong(obj: JSONObject?): OnlineSong? {
        if (obj == null) return null
        val id = obj.optString("videoId", "")
        if (id.isBlank()) return null
        return OnlineSong(
            videoId = id,
            title = obj.optString("title", ""),
            artist = obj.optString("artist", ""),
            albumName = obj.optStr("albumName"),
            albumId = obj.optStr("albumId"),
            artistId = obj.optStr("artistId"),
            duration = obj.optStr("duration"),
            durationMs = obj.optLong("durationMs", 0L),
            thumbnailUrl = obj.optStr("thumbnailUrl"),
            animatedThumbnailUrl = obj.optStr("animatedThumbnailUrl"),
            isExplicit = obj.optBoolean("isExplicit", false),
            isVideo = obj.optBoolean("isVideo", false),
            thumbnailRatio = if (obj.has("thumbnailRatio") && !obj.isNull("thumbnailRatio")) obj.optDouble("thumbnailRatio").toFloat() else null,
            musicVideoType = obj.optStr("musicVideoType")
        )
    }

    private fun parseAlbum(obj: JSONObject?): OnlineAlbum? {
        if (obj == null) return null
        val id = obj.optString("browseId", "")
        if (id.isBlank()) return null
        val artistsArr = obj.optJSONArray("artists") ?: JSONArray()
        val artists = buildList {
            for (i in 0 until artistsArr.length()) {
                val a = artistsArr.optJSONObject(i) ?: continue
                add(OnlineArtistRef(name = a.optString("name", ""), id = a.optStr("id")))
            }
        }
        return OnlineAlbum(
            browseId = id,
            playlistId = obj.optStr("playlistId"),
            title = obj.optString("title", ""),
            artists = artists,
            year = if (obj.has("year") && !obj.isNull("year")) obj.optInt("year") else null,
            thumbnailUrl = obj.optStr("thumbnailUrl"),
            songCount = obj.optStr("songCount")
        )
    }

    private fun parseArtist(obj: JSONObject?): OnlineArtist? {
        if (obj == null) return null
        val id = obj.optString("browseId", "")
        if (id.isBlank()) return null
        return OnlineArtist(
            browseId = id,
            title = obj.optString("title", ""),
            thumbnailUrl = obj.optStr("thumbnailUrl"),
            subscriberCount = obj.optStr("subscriberCount"),
            shuffleEndpoint = obj.optStr("shuffleEndpoint"),
            radioEndpoint = obj.optStr("radioEndpoint"),
            isSubscribed = obj.optBoolean("isSubscribed", false)
        )
    }

    private fun parsePlaylist(obj: JSONObject?): OnlinePlaylist? {
        if (obj == null) return null
        val id = obj.optString("playlistId", "")
        if (id.isBlank()) return null
        val authorObj = obj.optJSONObject("author")
        val author = authorObj?.let { OnlineArtistRef(name = it.optString("name", ""), id = it.optStr("id")) }
        return OnlinePlaylist(
            playlistId = id,
            title = obj.optString("title", ""),
            author = author,
            songCount = obj.optStr("songCount"),
            thumbnailUrl = obj.optStr("thumbnailUrl"),
            color = if (obj.has("color") && !obj.isNull("color")) obj.optLong("color") else null
        )
    }
}
