package com.codetrio.spatialflow.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.codetrio.spatialflow.data.db.MusicDatabase
import com.codetrio.spatialflow.data.db.PlaylistEntity
import com.codetrio.spatialflow.data.db.PlaylistSongEntity
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Universal Playlist Transfer & Conversion Manager.
 * Supports complete import and export for:
 * 1. M3U / M3U8 (Universal UTF-8)
 * 2. PLS (Winamp / Internet Radio)
 * 3. XSPF (XML Shareable Playlist Format)
 * 4. WPL (Windows Media Player)
 * 5. iTunes / Apple Music XML (plist)
 * 6. CSV & JSON
 */
object PlaylistTransferManager {
    private const val TAG = "PlaylistTransferManager"

    enum class PlaylistFormat(
        val extension: String,
        val mimeType: String,
        val displayName: String
    ) {
        M3U8("m3u8", "audio/x-mpegurl", "M3U8 (Universal UTF-8)"),
        M3U("m3u", "audio/x-mpegurl", "M3U Playlist"),
        PLS("pls", "audio/x-scpls", "PLS (Winamp / Radio)"),
        XSPF("xspf", "application/xspf+xml", "XSPF (XML Shareable)"),
        WPL("wpl", "application/vnd.ms-wpl", "WPL (Windows Media)"),
        ITUNES_XML("xml", "application/xml", "iTunes / Apple Music XML"),
        JSON("json", "application/json", "JSON Playlist Data"),
        CSV("csv", "text/csv", "CSV Spreadsheet")
    }

    data class ExportedTrack(
        val title: String,
        val artist: String = "",
        val album: String = "",
        val durationSeconds: Long = -1L,
        val pathOrUrl: String = "",
        val videoId: String? = null
    )

    data class ParsedPlaylist(
        val name: String,
        val tracks: List<ExportedTrack>
    )

    // ─────────────────────────────────────────────────────────────────────────
    // EXPORT IMPLEMENTATIONS
    // ─────────────────────────────────────────────────────────────────────────

    fun exportPlaylistToString(
        format: PlaylistFormat,
        playlistTitle: String,
        songs: List<PlaylistSongEntity>
    ): String {
        val tracks = songs.map { it.toExportedTrack() }
        return when (format) {
            PlaylistFormat.M3U, PlaylistFormat.M3U8 -> exportToM3U(tracks)
            PlaylistFormat.PLS -> exportToPLS(tracks)
            PlaylistFormat.XSPF -> exportToXSPF(playlistTitle, tracks)
            PlaylistFormat.WPL -> exportToWPL(playlistTitle, tracks)
            PlaylistFormat.ITUNES_XML -> exportToITunesXml(playlistTitle, tracks)
            PlaylistFormat.CSV -> exportToCSV(tracks)
            PlaylistFormat.JSON -> exportToJSON(playlistTitle, tracks)
        }
    }

    private fun exportToM3U(tracks: List<ExportedTrack>): String = buildString {
        appendLine("#EXTM3U")
        tracks.forEach { track ->
            val metaTitle = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
            val dur = if (track.durationSeconds >= 0) track.durationSeconds else -1
            appendLine("#EXTINF:$dur,$metaTitle")
            appendLine(track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" })
        }
    }

    private fun exportToPLS(tracks: List<ExportedTrack>): String = buildString {
        appendLine("[playlist]")
        tracks.forEachIndexed { index, track ->
            val num = index + 1
            val metaTitle = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
            val url = track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" }
            appendLine("File$num=$url")
            if (metaTitle.isNotBlank()) {
                appendLine("Title$num=$metaTitle")
            }
            appendLine("Length$num=${if (track.durationSeconds >= 0) track.durationSeconds else -1}")
        }
        appendLine("NumberOfEntries=${tracks.size}")
        appendLine("Version=2")
    }

    private fun exportToXSPF(playlistTitle: String, tracks: List<ExportedTrack>): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        appendLine("<playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\">")
        appendLine("  <title>${escapeXml(playlistTitle)}</title>")
        appendLine("  <creator>SpatialFlow</creator>")
        appendLine("  <trackList>")
        tracks.forEach { track ->
            appendLine("    <track>")
            val url = track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" }
            appendLine("      <location>${escapeXml(url)}</location>")
            appendLine("      <title>${escapeXml(track.title)}</title>")
            if (track.artist.isNotBlank()) {
                appendLine("      <creator>${escapeXml(track.artist)}</creator>")
            }
            if (track.album.isNotBlank()) {
                appendLine("      <album>${escapeXml(track.album)}</album>")
            }
            if (track.durationSeconds > 0) {
                appendLine("      <duration>${track.durationSeconds * 1000}</duration>")
            }
            appendLine("    </track>")
        }
        appendLine("  </trackList>")
        appendLine("</playlist>")
    }

    private fun exportToWPL(playlistTitle: String, tracks: List<ExportedTrack>): String = buildString {
        appendLine("<?wpl version=\"1.0\"?>")
        appendLine("<smil>")
        appendLine("  <head>")
        appendLine("    <meta name=\"Generator\" content=\"SpatialFlow\"/>")
        appendLine("    <title>${escapeXml(playlistTitle)}</title>")
        appendLine("  </head>")
        appendLine("  <body>")
        appendLine("    <seq>")
        tracks.forEach { track ->
            val src = track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" }
            val metaTitle = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
            val durMs = if (track.durationSeconds > 0) track.durationSeconds * 1000 else 0
            appendLine("      <media src=\"${escapeXml(src)}\" title=\"${escapeXml(metaTitle)}\" dur=\"$durMs\"/>")
        }
        appendLine("    </seq>")
        appendLine("  </body>")
        appendLine("</smil>")
    }

    private fun exportToITunesXml(playlistTitle: String, tracks: List<ExportedTrack>): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        appendLine("<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">")
        appendLine("<plist version=\"1.0\">")
        appendLine("<dict>")
        appendLine("  <key>Major Version</key><integer>1</integer>")
        appendLine("  <key>Minor Version</key><integer>1</integer>")
        appendLine("  <key>Application Version</key><string>SpatialFlow</string>")
        appendLine("  <key>Tracks</key>")
        appendLine("  <dict>")
        tracks.forEachIndexed { index, track ->
            val id = index + 1
            appendLine("    <key>$id</key>")
            appendLine("    <dict>")
            appendLine("      <key>Track ID</key><integer>$id</integer>")
            appendLine("      <key>Name</key><string>${escapeXml(track.title)}</string>")
            if (track.artist.isNotBlank()) {
                appendLine("      <key>Artist</key><string>${escapeXml(track.artist)}</string>")
            }
            if (track.album.isNotBlank()) {
                appendLine("      <key>Album</key><string>${escapeXml(track.album)}</string>")
            }
            if (track.durationSeconds > 0) {
                appendLine("      <key>Total Time</key><integer>${track.durationSeconds * 1000}</integer>")
            }
            val loc = track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" }
            appendLine("      <key>Location</key><string>${escapeXml(loc)}</string>")
            appendLine("    </dict>")
        }
        appendLine("  </dict>")
        appendLine("  <key>Playlists</key>")
        appendLine("  <array>")
        appendLine("    <dict>")
        appendLine("      <key>Name</key><string>${escapeXml(playlistTitle)}</string>")
        appendLine("      <key>Playlist Items</key>")
        appendLine("      <array>")
        tracks.indices.forEach { index ->
            appendLine("        <dict><key>Track ID</key><integer>${index + 1}</integer></dict>")
        }
        appendLine("      </array>")
        appendLine("    </dict>")
        appendLine("  </array>")
        appendLine("</dict>")
        appendLine("</plist>")
    }

    private fun exportToCSV(tracks: List<ExportedTrack>): String = buildString {
        appendLine("title,artist,album,duration,path")
        tracks.forEach { track ->
            val dur = if (track.durationSeconds >= 0) track.durationSeconds else 0
            val path = track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" }
            appendLine("${escapeCsv(track.title)},${escapeCsv(track.artist)},${escapeCsv(track.album)},$dur,${escapeCsv(path)}")
        }
    }

    private fun exportToJSON(playlistTitle: String, tracks: List<ExportedTrack>): String {
        val root = JsonObject()
        root.addProperty("name", playlistTitle)
        val arr = JsonArray()
        tracks.forEach { track ->
            val obj = JsonObject()
            obj.addProperty("title", track.title)
            obj.addProperty("artist", track.artist)
            obj.addProperty("album", track.album)
            obj.addProperty("duration", track.durationSeconds)
            obj.addProperty("path", track.pathOrUrl.ifBlank { "https://music.youtube.com/watch?v=${track.videoId ?: ""}" })
            track.videoId?.let { obj.addProperty("videoId", it) }
            arr.add(obj)
        }
        root.add("tracks", arr)
        return Gson().toJson(root)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PARSE IMPLEMENTATIONS & AUTO-DETECTION
    // ─────────────────────────────────────────────────────────────────────────

    fun parsePlaylist(fileName: String, content: String): ParsedPlaylist {
        val trimmed = content.trim()
        val defaultTitle = fileName.substringBeforeLast(".").ifBlank { "Imported Playlist" }

        return try {
            when {
                trimmed.startsWith("#EXTM3U", ignoreCase = true) || fileName.endsWith(".m3u", ignoreCase = true) || fileName.endsWith(".m3u8", ignoreCase = true) -> {
                    parseM3U(defaultTitle, trimmed)
                }
                trimmed.startsWith("[playlist]", ignoreCase = true) || fileName.endsWith(".pls", ignoreCase = true) -> {
                    parsePLS(defaultTitle, trimmed)
                }
                trimmed.contains("xmlns=\"http://xspf.org/ns/0/\"") || fileName.endsWith(".xspf", ignoreCase = true) -> {
                    parseXSPF(defaultTitle, trimmed)
                }
                trimmed.startsWith("<?wpl", ignoreCase = true) || (trimmed.contains("<smil") && trimmed.contains("<seq>")) || fileName.endsWith(".wpl", ignoreCase = true) -> {
                    parseWPL(defaultTitle, trimmed)
                }
                (trimmed.contains("<!DOCTYPE plist") || trimmed.contains("<plist")) && (trimmed.contains("<key>Tracks</key>") || trimmed.contains("<key>Playlists</key>")) -> {
                    parseITunesXml(defaultTitle, trimmed)
                }
                trimmed.startsWith("{") || fileName.endsWith(".json", ignoreCase = true) -> {
                    parseJSON(defaultTitle, trimmed)
                }
                trimmed.contains(",") && (trimmed.startsWith("title,") || fileName.endsWith(".csv", ignoreCase = true)) -> {
                    parseCSV(defaultTitle, trimmed)
                }
                else -> {
                    // Fallback to M3U line parser
                    parseM3U(defaultTitle, trimmed)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing playlist file '$fileName': ${e.message}", e)
            parseM3U(defaultTitle, trimmed)
        }
    }

    private fun parseM3U(defaultTitle: String, content: String): ParsedPlaylist {
        val tracks = mutableListOf<ExportedTrack>()
        val lines = content.lines()
        var currentDuration = -1L
        var currentTitle = ""
        var currentArtist = ""

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val meta = line.removePrefix("#EXTINF:").trim()
                val commaIdx = meta.indexOf(',')
                if (commaIdx != -1) {
                    val durStr = meta.substring(0, commaIdx).trim()
                    currentDuration = durStr.toDoubleOrNull()?.toLong() ?: -1L
                    val rawTitle = meta.substring(commaIdx + 1).trim()
                    val split = rawTitle.split(" - ", limit = 2)
                    if (split.size == 2) {
                        currentArtist = split[0].trim()
                        currentTitle = split[1].trim()
                    } else {
                        currentTitle = rawTitle
                        currentArtist = ""
                    }
                }
            } else if (line.isNotBlank() && !line.startsWith("#")) {
                val url = line
                val vId = extractVideoId(url)
                tracks.add(
                    ExportedTrack(
                        title = currentTitle.ifBlank { extractTitleFromPathOrUrl(url) },
                        artist = currentArtist,
                        durationSeconds = currentDuration,
                        pathOrUrl = url,
                        videoId = vId
                    )
                )
                currentDuration = -1L
                currentTitle = ""
                currentArtist = ""
            }
            i++
        }
        return ParsedPlaylist(defaultTitle, tracks)
    }

    private fun parsePLS(defaultTitle: String, content: String): ParsedPlaylist {
        val kvMap = mutableMapOf<String, String>()
        content.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isNotBlank() && !trimmed.startsWith("#") && !trimmed.startsWith("[")) {
                val eqIdx = trimmed.indexOf('=')
                if (eqIdx != -1) {
                    val key = trimmed.substring(0, eqIdx).trim().lowercase()
                    val value = trimmed.substring(eqIdx + 1).trim()
                    kvMap[key] = value
                }
            }
        }

        val count = kvMap["numberofentries"]?.toIntOrNull() ?: 500
        val tracks = mutableListOf<ExportedTrack>()
        for (n in 1..count) {
            val file = kvMap["file$n"] ?: continue
            val rawTitle = kvMap["title$n"].orEmpty()
            val len = kvMap["length$n"]?.toDoubleOrNull()?.toLong() ?: -1L
            val (artist, title) = splitArtistTitle(rawTitle)
            tracks.add(
                ExportedTrack(
                    title = title.ifBlank { extractTitleFromPathOrUrl(file) },
                    artist = artist,
                    durationSeconds = len,
                    pathOrUrl = file,
                    videoId = extractVideoId(file)
                )
            )
        }
        return ParsedPlaylist(defaultTitle, tracks)
    }

    private fun parseXSPF(defaultTitle: String, content: String): ParsedPlaylist {
        val tracks = mutableListOf<ExportedTrack>()
        var playlistName = defaultTitle

        try {
            val factory = DocumentBuilderFactory.newInstance()
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(content.byteInputStream())
            doc.documentElement.normalize()

            val titleNodes = doc.getElementsByTagName("title")
            if (titleNodes.length > 0 && titleNodes.item(0).parentNode == doc.documentElement) {
                playlistName = titleNodes.item(0).textContent.trim().ifBlank { defaultTitle }
            }

            val trackNodes = doc.getElementsByTagName("track")
            for (i in 0 until trackNodes.length) {
                val node = trackNodes.item(i)
                if (node.nodeType == Node.ELEMENT_NODE) {
                    val elem = node as Element
                    val location = elem.getElementsByTagName("location").item(0)?.textContent?.trim().orEmpty()
                    val title = elem.getElementsByTagName("title").item(0)?.textContent?.trim().orEmpty()
                    val creator = elem.getElementsByTagName("creator").item(0)?.textContent?.trim().orEmpty()
                    val album = elem.getElementsByTagName("album").item(0)?.textContent?.trim().orEmpty()
                    val durMs = elem.getElementsByTagName("duration").item(0)?.textContent?.trim()?.toLongOrNull() ?: -1L
                    val durSec = if (durMs > 0) durMs / 1000L else -1L

                    tracks.add(
                        ExportedTrack(
                            title = title.ifBlank { extractTitleFromPathOrUrl(location) },
                            artist = creator,
                            album = album,
                            durationSeconds = durSec,
                            pathOrUrl = location,
                            videoId = extractVideoId(location)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed XML parsing XSPF: ${e.message}")
        }

        return ParsedPlaylist(playlistName, tracks)
    }

    private fun parseWPL(defaultTitle: String, content: String): ParsedPlaylist {
        val tracks = mutableListOf<ExportedTrack>()
        var playlistName = defaultTitle

        try {
            val factory = DocumentBuilderFactory.newInstance()
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(content.byteInputStream())
            doc.documentElement.normalize()

            val titleNodes = doc.getElementsByTagName("title")
            if (titleNodes.length > 0) {
                playlistName = titleNodes.item(0).textContent.trim().ifBlank { defaultTitle }
            }

            val mediaNodes = doc.getElementsByTagName("media")
            for (i in 0 until mediaNodes.length) {
                val elem = mediaNodes.item(i) as Element
                val src = elem.getAttribute("src").trim()
                val rawTitle = elem.getAttribute("title").trim()
                val durMs = elem.getAttribute("dur").toLongOrNull() ?: -1L
                val durSec = if (durMs > 0) durMs / 1000L else -1L
                val (artist, title) = splitArtistTitle(rawTitle)

                tracks.add(
                    ExportedTrack(
                        title = title.ifBlank { extractTitleFromPathOrUrl(src) },
                        artist = artist,
                        durationSeconds = durSec,
                        pathOrUrl = src,
                        videoId = extractVideoId(src)
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed XML parsing WPL: ${e.message}")
        }

        return ParsedPlaylist(playlistName, tracks)
    }

    private fun parseITunesXml(defaultTitle: String, content: String): ParsedPlaylist {
        val tracks = mutableListOf<ExportedTrack>()
        var playlistName = defaultTitle
        try {
            val factory = DocumentBuilderFactory.newInstance()
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(content.byteInputStream())
            doc.documentElement.normalize()

            val dicts = doc.getElementsByTagName("dict")
            for (i in 0 until dicts.length) {
                val elem = dicts.item(i) as Element
                val children = elem.childNodes
                var trackName = ""
                var trackArtist = ""
                var trackAlbum = ""
                var trackLocation = ""
                var trackDurationMs = -1L
                var hasTrackId = false
                var hasPlaylistItems = false

                for (j in 0 until children.length) {
                    val child = children.item(j)
                    if (child.nodeName.equals("key", ignoreCase = true)) {
                        val keyName = child.textContent.trim()
                        val nextValNode = getNextElementSibling(child)
                        val valText = nextValNode?.textContent?.trim().orEmpty()
                        when (keyName) {
                            "Track ID" -> hasTrackId = true
                            "Name" -> trackName = valText
                            "Artist" -> trackArtist = valText
                            "Album" -> trackAlbum = valText
                            "Location" -> trackLocation = valText
                            "Total Time" -> trackDurationMs = valText.toLongOrNull() ?: -1L
                            "Playlist Items" -> hasPlaylistItems = true
                        }
                    }
                }

                if (hasPlaylistItems && trackName.isNotBlank()) {
                    playlistName = trackName
                }

                if (hasTrackId && !hasPlaylistItems && (trackLocation.isNotBlank() || trackName.isNotBlank())) {
                    tracks.add(
                        ExportedTrack(
                            title = trackName.ifBlank { extractTitleFromPathOrUrl(trackLocation) },
                            artist = trackArtist,
                            album = trackAlbum,
                            durationSeconds = if (trackDurationMs > 0) trackDurationMs / 1000L else -1L,
                            pathOrUrl = trackLocation,
                            videoId = extractVideoId(trackLocation)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed parsing iTunes plist XML: ${e.message}")
        }

        return ParsedPlaylist(playlistName, tracks)
    }

    private fun parseCSV(defaultTitle: String, content: String): ParsedPlaylist {
        val tracks = mutableListOf<ExportedTrack>()
        val lines = content.lines()
        val startIndex = if (lines.firstOrNull()?.contains("title", ignoreCase = true) == true) 1 else 0

        for (i in startIndex until lines.size) {
            val line = lines[i].trim()
            if (line.isBlank()) continue
            val parts = parseCsvLine(line)
            if (parts.isNotEmpty()) {
                val title = parts.getOrNull(0).orEmpty()
                val artist = parts.getOrNull(1).orEmpty()
                val album = parts.getOrNull(2).orEmpty()
                val dur = parts.getOrNull(3)?.toLongOrNull() ?: -1L
                val path = parts.getOrNull(4).orEmpty()

                tracks.add(
                    ExportedTrack(
                        title = title.ifBlank { extractTitleFromPathOrUrl(path) },
                        artist = artist,
                        album = album,
                        durationSeconds = dur,
                        pathOrUrl = path,
                        videoId = extractVideoId(path)
                    )
                )
            }
        }
        return ParsedPlaylist(defaultTitle, tracks)
    }

    private fun parseJSON(defaultTitle: String, content: String): ParsedPlaylist {
        val gson = Gson()
        val json = gson.fromJson(content, JsonObject::class.java)
        val title = json.get("name")?.asString?.ifBlank { defaultTitle } ?: defaultTitle
        val tracks = mutableListOf<ExportedTrack>()

        val tracksArray = json.getAsJsonArray("tracks")
            ?: json.getAsJsonArray("items")
            ?: json.getAsJsonArray("songs")

        tracksArray?.forEach { elem ->
            if (elem.isJsonObject) {
                val obj = elem.asJsonObject
                val tTitle = obj.get("title")?.asString
                    ?: obj.get("name")?.asString
                    ?: ""
                val tArtist = obj.get("artist")?.asString.orEmpty()
                val tAlbum = obj.get("album")?.asString.orEmpty()
                val tDur = obj.get("duration")?.asLong ?: -1L
                val tPath = obj.get("path")?.asString
                    ?: obj.get("url")?.asString
                    ?: obj.get("location")?.asString
                    ?: ""
                val vId = obj.get("videoId")?.asString ?: extractVideoId(tPath)

                tracks.add(
                    ExportedTrack(
                        title = tTitle.ifBlank { extractTitleFromPathOrUrl(tPath) },
                        artist = tArtist,
                        album = tAlbum,
                        durationSeconds = tDur,
                        pathOrUrl = tPath,
                        videoId = vId
                    )
                )
            }
        }
        return ParsedPlaylist(title, tracks)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DATABASE IMPORT INTEGRATION
    // ─────────────────────────────────────────────────────────────────────────

    suspend fun importPlaylistToDatabase(
        context: Context,
        uri: Uri
    ): Result<Pair<PlaylistEntity, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            var fileName = "imported_playlist"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx != -1 && cursor.moveToFirst()) {
                    fileName = cursor.getString(nameIdx) ?: fileName
                }
            }

            val content = context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            } ?: error("Unable to open playlist file stream")

            val parsed = parsePlaylist(fileName, content)
            if (parsed.tracks.isEmpty()) {
                error("No tracks found in playlist file")
            }

            val db = MusicDatabase.getDatabase(context)
            val playlistDao = db.playlistDao()

            val playlistEntity = PlaylistEntity(
                title = parsed.name,
                createdAt = System.currentTimeMillis()
            )
            val playlistId = playlistDao.insertPlaylist(playlistEntity)
            val savedPlaylist = playlistEntity.copy(id = playlistId)

            val songEntities = parsed.tracks.mapIndexed { index, track ->
                track.toSongEntity(playlistId, index)
            }
            playlistDao.insertPlaylistSongs(songEntities)

            Pair(savedPlaylist, songEntities.size)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    fun PlaylistSongEntity.toExportedTrack(): ExportedTrack {
        val durSec = if (duration > 0) duration / 1000L else -1L
        val uri = when {
            songId.length == 11 -> "https://music.youtube.com/watch?v=$songId"
            thumbnailUrl != null && !thumbnailUrl.startsWith("http") -> thumbnailUrl
            else -> songId
        }
        return ExportedTrack(
            title = title,
            artist = artist,
            album = album,
            durationSeconds = durSec,
            pathOrUrl = uri,
            videoId = if (songId.length == 11) songId else null
        )
    }

    fun ExportedTrack.toSongEntity(playlistId: Long, position: Int): PlaylistSongEntity {
        val resolvedSongId = videoId ?: extractVideoId(pathOrUrl) ?: pathOrUrl.ifBlank { "${title}_$position" }
        val durationMs = if (durationSeconds > 0) durationSeconds * 1000L else 0L
        return PlaylistSongEntity(
            playlistId = playlistId,
            songId = resolvedSongId,
            title = title.ifBlank { "Track ${position + 1}" },
            artist = artist.ifBlank { "Unknown Artist" },
            album = album.ifBlank { "Imported Playlist" },
            duration = durationMs,
            thumbnailUrl = if (pathOrUrl.startsWith("http") && !pathOrUrl.contains("youtube.com")) pathOrUrl else null,
            position = position
        )
    }

    fun extractVideoId(url: String): String? {
        if (url.length == 11 && url.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) {
            return url
        }
        val patterns = listOf(
            Regex("[?&]v=([a-zA-Z0-9_-]{11})"),
            Regex("youtu\\.be/([a-zA-Z0-9_-]{11})"),
            Regex("youtube\\.com/shorts/([a-zA-Z0-9_-]{11})"),
            Regex("music\\.youtube\\.com/watch\\?v=([a-zA-Z0-9_-]{11})")
        )
        for (pattern in patterns) {
            val match = pattern.find(url)
            if (match != null) {
                return match.groupValues[1]
            }
        }
        return null
    }

    private fun extractTitleFromPathOrUrl(path: String): String {
        val clean = path.substringBefore("?").trimEnd('/')
        val lastSegment = clean.substringAfterLast('/').substringAfterLast('\\')
        return lastSegment.substringBeforeLast('.').ifBlank { "Track" }
    }

    private fun splitArtistTitle(raw: String): Pair<String, String> {
        val split = raw.split(" - ", limit = 2)
        return if (split.size == 2) {
            Pair(split[0].trim(), split[1].trim())
        } else {
            Pair("", raw.trim())
        }
    }

    private fun escapeXml(str: String): String {
        return str.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun escapeCsv(str: String): String {
        if (str.contains(",") || str.contains("\"") || str.contains("\n")) {
            return "\"${str.replace("\"", "\"\"")}\""
        }
        return str
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '\"') {
                        current.append('\"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }

    private fun getNextElementSibling(node: Node): Node? {
        var sibling = node.nextSibling
        while (sibling != null) {
            if (sibling.nodeType == Node.ELEMENT_NODE) {
                return sibling
            }
            sibling = sibling.nextSibling
        }
        return null
    }
}
