package com.codetrio.spatialflow.ui.player.canvas

import android.content.Context
import android.util.Base64
import android.util.Log
import com.codetrio.spatialflow.SpatialFlowApplication
import com.codetrio.spatialflow.data.network.KtorClientProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.KotlinxSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Fetches Apple Music live animated motion artwork / editorial video loops
 * for Songs, Albums, Artists, and Playlists with self-healing token refresh.
 */
internal object AppleMusicCanvasProvider {

    private const val TAG = "AppleMusicCanvas"

    // Active fallback token extracted from Apple Music Web Player (configured via BuildConfig)
    private val FALLBACK_APPLE_MUSIC_TOKEN: String
        get() = com.codetrio.spatialflow.BuildConfig.APPLE_MUSIC_FALLBACK_TOKEN.trim()

    private const val AMP_BASE_URL = "https://amp-api.music.apple.com"
    private const val CACHE_TTL_MS = 1000L * 60 * 60 * 24 // 24 Hours

    private val json = KtorClientProvider.defaultJson

    private val client by lazy {
        HttpClient(OkHttp) {
            engine {
                preconfigured = com.codetrio.spatialflow.data.network.NetworkHub.apiClient
            }
            install(ContentNegotiation) {
                json(json)
                register(ContentType.Text.JavaScript, KotlinxSerializationConverter(json))
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 25_000
                socketTimeoutMillis = 25_000
            }
            install(ContentEncoding) {
                gzip()
                deflate()
            }
            expectSuccess = false
        }
    }

    private val tokenLock = Any()
    @Volatile private var activeToken: String? = null
    @Volatile private var tokenExpiryMs: Long = 0L

    private fun decodeJwtPayload(jwt: String): String? {
        return runCatching {
            val parts = jwt.split(".")
            if (parts.size < 2) return null
            val payloadBase64 = parts[1]
            val decodedBytes = Base64.decode(payloadBase64, Base64.URL_SAFE or Base64.NO_PADDING)
            String(decodedBytes, Charsets.UTF_8)
        }.getOrNull()
    }

    private fun parseJwtExpiry(jwt: String): Long {
        return runCatching {
            val jsonStr = decodeJwtPayload(jwt) ?: return@runCatching 0L
            val parsed = json.parseToJsonElement(jsonStr).jsonObject
            val expSeconds = parsed["exp"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            expSeconds * 1000L
        }.getOrDefault(0L)
    }

    private fun getEffectiveToken(): String {
        val current = activeToken
        if (!current.isNullOrBlank() && tokenExpiryMs > System.currentTimeMillis() + 60_000L) {
            return current
        }
        synchronized(tokenLock) {
            if (!activeToken.isNullOrBlank() && tokenExpiryMs > System.currentTimeMillis() + 60_000L) {
                return activeToken!!
            }
            // Check SharedPreferences cache
            val context = runCatching { SpatialFlowApplication.instance }.getOrNull()
            if (context != null) {
                val prefs = context.getSharedPreferences("AppleMusicCache", Context.MODE_PRIVATE)
                val cached = prefs.getString("cached_amp_token", null)
                val exp = prefs.getLong("cached_amp_token_exp", 0L)
                if (!cached.isNullOrBlank() && exp > System.currentTimeMillis() + 60_000L) {
                    activeToken = cached
                    tokenExpiryMs = exp
                    return cached
                }
            }
            val fallback = FALLBACK_APPLE_MUSIC_TOKEN
            if (fallback.isNotBlank()) {
                val fallbackExp = parseJwtExpiry(fallback)
                activeToken = fallback
                tokenExpiryMs = fallbackExp
                return fallback
            }
            return ""
        }
    }

    /**
     * Dynamically scrapes the latest AMPWebPlay bearer token from music.apple.com web bundle
     * if the hardcoded token is expired or revoked.
     */
    private suspend fun refreshWebToken(): String? = withContext(Dispatchers.IO) {
        try {
            Log.i(TAG, "Attempting to dynamically refresh Apple Music token from web player...")
            val htmlResponse = client.get("https://music.apple.com/us/new") {
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            }
            if (htmlResponse.status != HttpStatusCode.OK) {
                Log.w(TAG, "Failed to load music.apple.com (HTTP ${htmlResponse.status})")
                return@withContext null
            }
            val html = htmlResponse.bodyAsText()
            val scriptMatch = Regex("""src=["']([^"']*/assets/index~[a-zA-Z0-9_-]+\.js)["']""").find(html)
                ?: Regex("""(/assets/index~[a-zA-Z0-9_-]+\.js)""").find(html)
            val scriptPath = scriptMatch?.groupValues?.getOrNull(1)
            if (scriptPath.isNullOrBlank()) {
                Log.w(TAG, "Could not find index asset script in Apple Music HTML")
                return@withContext null
            }

            val scriptUrl = if (scriptPath.startsWith("http")) scriptPath else "https://music.apple.com$scriptPath"
            val scriptResponse = client.get(scriptUrl) {
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            }
            if (scriptResponse.status != HttpStatusCode.OK) {
                Log.w(TAG, "Failed to fetch index script $scriptUrl (HTTP ${scriptResponse.status})")
                return@withContext null
            }
            val scriptContent = scriptResponse.bodyAsText()
            val jwtRegex = Regex("""(eyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})""")
            val matches = jwtRegex.findAll(scriptContent)

            for (match in matches) {
                val tokenCandidate = match.value
                val payload = decodeJwtPayload(tokenCandidate)
                if (payload != null && payload.contains("AMPWebPlay")) {
                    val exp = parseJwtExpiry(tokenCandidate)
                    if (exp > System.currentTimeMillis()) {
                        Log.i(TAG, "Successfully refreshed Apple Music token (exp: $exp)")
                        synchronized(tokenLock) {
                            activeToken = tokenCandidate
                            tokenExpiryMs = exp
                            runCatching {
                                SpatialFlowApplication.instance.getSharedPreferences("AppleMusicCache", Context.MODE_PRIVATE)
                                    .edit()
                                    .putString("cached_amp_token", tokenCandidate)
                                    .putLong("cached_amp_token_exp", exp)
                                    .apply()
                            }
                        }
                        return@withContext tokenCandidate
                    }
                }
            }
            Log.w(TAG, "No valid AMPWebPlay token found in script bundle")
            null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Error refreshing Apple Music web token: ${e.message}")
            null
        }
    }

    private suspend fun getWithAuth(
        urlString: String,
        block: HttpRequestBuilder.() -> Unit = {}
    ): HttpResponse {
        val token = getEffectiveToken()
        val response = client.get(urlString) {
            header("Authorization", "Bearer $token")
            header("Origin", "https://music.apple.com")
            header("Referer", "https://music.apple.com/")
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            block()
        }
        if (response.status == HttpStatusCode.Unauthorized) {
            Log.w(TAG, "Apple Music API returned 401 Unauthorized. Refreshing token and retrying...")
            val newToken = refreshWebToken()
            if (!newToken.isNullOrBlank()) {
                return client.get(urlString) {
                    header("Authorization", "Bearer $newToken")
                    header("Origin", "https://music.apple.com")
                    header("Referer", "https://music.apple.com/")
                    header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    block()
                }
            }
        }
        return response
    }

    private data class CacheEntry(val value: CanvasArtwork?, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private fun cacheKey(prefix: String, vararg parts: String): String =
        "$prefix|" + parts.joinToString("|") { it.trim().lowercase(Locale.ROOT) }

    /**
     * Resolves live motion artwork for an Album by album title and artist.
     */
    suspend fun getByAlbumArtist(
        album: String,
        artist: String,
        storefront: String = "us",
    ): CanvasArtwork? = withContext(Dispatchers.IO) {
        val key = cacheKey("sa", album, artist, storefront)
        cache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return@withContext it.value }

        var result = searchAndFetchMotion(album, artist, album, storefront, "albums")
        if (result == null && !storefront.equals("us", ignoreCase = true)) {
            result = searchAndFetchMotion(album, artist, album, "us", "albums")
        }

        if (result != null) cache[key] = CacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
        result
    }

    /**
     * Resolves live motion artwork for a Song.
     */
    suspend fun getBySongArtist(
        song: String,
        artist: String,
        album: String? = null,
        storefront: String = "us",
    ): CanvasArtwork? = withContext(Dispatchers.IO) {
        val key = cacheKey("song", song, artist, album ?: "", storefront)
        cache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return@withContext it.value }

        var result = searchAndFetchMotion(song, artist, album, storefront, "songs")
        if (result == null && !storefront.equals("us", ignoreCase = true)) {
            result = searchAndFetchMotion(song, artist, album, "us", "songs")
        }

        if (result != null) cache[key] = CacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
        result
    }

    /**
     * Resolves live motion artwork for an Album by Apple Music Album ID.
     */
    suspend fun getByAlbumId(
        albumId: String,
        storefront: String = "us",
    ): CanvasArtwork? = withContext(Dispatchers.IO) {
        val key = cacheKey("id", albumId, storefront)
        cache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return@withContext it.value }

        var result = fetchMotionArtwork(albumId, storefront, null)
        if (result == null && !storefront.equals("us", ignoreCase = true)) {
            result = fetchMotionArtwork(albumId, "us", null)
        }

        cache[key] = CacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
        result
    }

    /**
     * Resolves live motion/hero video loop for an Artist.
     */
    suspend fun getByArtist(
        artistName: String,
        storefront: String = "us",
    ): CanvasArtwork? = withContext(Dispatchers.IO) {
        val cleanArtist = artistName
            .replace("\u200e", "")
            .replace("\u200f", "")
            .trim()
        if (cleanArtist.isBlank()) return@withContext null

        val key = cacheKey("artist", cleanArtist, storefront)
        cache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return@withContext it.value }

        var result = queryArtistMotion(cleanArtist, storefront)
        if (result == null && !storefront.equals("us", ignoreCase = true)) {
            result = queryArtistMotion(cleanArtist, "us")
        }

        if (result != null) cache[key] = CacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
        result
    }

    private suspend fun queryArtistMotion(artistName: String, storefront: String): CanvasArtwork? {
        return runCatching {
            val searchUrl = "$AMP_BASE_URL/v1/catalog/$storefront/search"
            val response = getWithAuth(searchUrl) {
                parameter("term", artistName)
                parameter("types", "artists")
                parameter("limit", "5")
                parameter("extend", "editorialVideo")
            }
            if (response.status != HttpStatusCode.OK) return@runCatching null

            val root = response.body<JsonObject>()
            val artists = root["results"]?.jsonObject?.get("artists")?.jsonObject?.get("data")?.jsonArray
                ?: return@runCatching null

            val normArtistName = com.codetrio.spatialflow.data.sourcepool.TrackMatching.normalize(artistName)

            for (elem in artists) {
                val artistObj = elem.jsonObject
                val attributes = artistObj["attributes"]?.jsonObject ?: continue
                val name = attributes["name"]?.jsonPrimitive?.contentOrNull ?: ""
                val artistId = artistObj["id"]?.jsonPrimitive?.contentOrNull

                // Match check to prevent tribute / cover bands
                val normResultName = com.codetrio.spatialflow.data.sourcepool.TrackMatching.normalize(name)
                val matches = normResultName == normArtistName ||
                    normResultName.contains(normArtistName) ||
                    normArtistName.contains(normResultName)
                if (!matches) continue

                // Check direct editorialVideo
                val ev = attributes["editorialVideo"]?.jsonObject
                var videoUrls = ev?.let { extractEditorialVideoUrls(it) }

                if (videoUrls?.animated.isNullOrBlank() && !artistId.isNullOrBlank()) {
                    // Try direct artist endpoint lookup
                    videoUrls = fetchArtistEditorialVideo(artistId, storefront)
                }

                if (videoUrls != null && (!videoUrls.animated.isNullOrBlank() || !videoUrls.animatedVertical.isNullOrBlank())) {
                    val artworkObj = attributes["artwork"]?.jsonObject
                    val artworkTemplate = artworkObj?.get("url")?.jsonPrimitive?.contentOrNull
                        ?: ev?.get("motionArtistSquare1x1")?.jsonObject?.get("previewFrame")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                        ?: ev?.get("motionArtistFullscreen16x9")?.jsonObject?.get("previewFrame")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                    val staticArtworkUrl = artworkTemplate
                        ?.replace("{w}", "1640")
                        ?.replace("{h}", "1640")
                        ?.replace("{f}", "jpg")
                    val video = videoUrls.animated ?: videoUrls.animatedVertical
                    return@runCatching CanvasArtwork(
                        name = name,
                        artist = name,
                        albumId = artistId,
                        albumName = name,
                        static = staticArtworkUrl,
                        animated = video,
                        animatedVertical = videoUrls.animatedVertical ?: video,
                        videoUrl = video,
                        videoUrlVertical = videoUrls.animatedVertical ?: video
                    )
                }
            }
            null
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "Error fetching artist motion for '$artistName': ${it.message}")
        }.getOrNull()
    }

    /**
     * Resolves live motion/animated cover loop for a Playlist (e.g., Apple Music Editorial Playlists).
     */
    suspend fun getByPlaylist(
        playlistTitle: String,
        curator: String? = null,
        storefront: String = "us",
    ): CanvasArtwork? = withContext(Dispatchers.IO) {
        if (playlistTitle.isBlank()) return@withContext null
        val key = cacheKey("playlist", playlistTitle, curator ?: "", storefront)
        cache[key]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return@withContext it.value }

        val result = runCatching {
            val query = if (!curator.isNullOrBlank() && !playlistTitle.contains(curator, ignoreCase = true)) {
                "$curator $playlistTitle"
            } else playlistTitle

            val searchUrl = "$AMP_BASE_URL/v1/catalog/$storefront/search"
            val response = getWithAuth(searchUrl) {
                parameter("term", query)
                parameter("types", "playlists")
                parameter("limit", "8")
                parameter("extend", "editorialVideo")
            }
            if (response.status != HttpStatusCode.OK) return@runCatching null

            val root = response.body<JsonObject>()
            val playlists = root["results"]?.jsonObject?.get("playlists")?.jsonObject?.get("data")?.jsonArray
                ?: return@runCatching null

            for (elem in playlists) {
                val playlistObj = elem.jsonObject
                val attributes = playlistObj["attributes"]?.jsonObject ?: continue
                val name = attributes["name"]?.jsonPrimitive?.contentOrNull ?: ""
                val curatorName = attributes["curatorName"]?.jsonPrimitive?.contentOrNull ?: curator
                val playlistId = playlistObj["id"]?.jsonPrimitive?.contentOrNull

                val ev = attributes["editorialVideo"]?.jsonObject
                var videoUrls = ev?.let { extractEditorialVideoUrls(it) }

                if (videoUrls?.animated.isNullOrBlank() && !playlistId.isNullOrBlank()) {
                    videoUrls = fetchPlaylistEditorialVideo(playlistId, storefront)
                }

                if (videoUrls != null && (!videoUrls.animated.isNullOrBlank() || !videoUrls.animatedVertical.isNullOrBlank())) {
                    val artworkObj = attributes["artwork"]?.jsonObject
                    val artworkTemplate = artworkObj?.get("url")?.jsonPrimitive?.contentOrNull
                    val staticArtworkUrl = artworkTemplate?.replace("{w}", "1200")?.replace("{h}", "1200")?.replace("{f}", "jpg")
                    val video = videoUrls.animated ?: videoUrls.animatedVertical
                    return@runCatching CanvasArtwork(
                        name = name,
                        artist = curatorName,
                        albumId = playlistId,
                        albumName = name,
                        static = staticArtworkUrl,
                        animated = video,
                        animatedVertical = videoUrls.animatedVertical ?: video,
                        videoUrl = video,
                        videoUrlVertical = videoUrls.animatedVertical ?: video
                    )
                }
            }
            null
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "Error fetching playlist motion for '$playlistTitle': ${it.message}")
        }.getOrNull()

        if (result != null) cache[key] = CacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
        result
    }

    private suspend fun fetchArtistEditorialVideo(artistId: String, storefront: String): EditorialVideoUrls? {
        return runCatching {
            val url = "$AMP_BASE_URL/v1/catalog/$storefront/artists/$artistId"
            val response = getWithAuth(url) {
                parameter("extend", "editorialVideo")
            }
            if (response.status != HttpStatusCode.OK) return@runCatching null
            val root = response.body<JsonObject>()
            val data = root["data"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@runCatching null
            val attributes = data["attributes"]?.jsonObject ?: return@runCatching null
            val ev = attributes["editorialVideo"]?.jsonObject ?: return@runCatching null
            extractEditorialVideoUrls(ev)
        }.getOrNull()
    }

    private suspend fun fetchPlaylistEditorialVideo(playlistId: String, storefront: String): EditorialVideoUrls? {
        return runCatching {
            val url = "$AMP_BASE_URL/v1/catalog/$storefront/playlists/$playlistId"
            val response = getWithAuth(url) {
                parameter("extend", "editorialVideo")
            }
            if (response.status != HttpStatusCode.OK) return@runCatching null
            val root = response.body<JsonObject>()
            val data = root["data"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@runCatching null
            val attributes = data["attributes"]?.jsonObject ?: return@runCatching null
            val ev = attributes["editorialVideo"]?.jsonObject ?: return@runCatching null
            extractEditorialVideoUrls(ev)
        }.getOrNull()
    }

    private suspend fun searchAndFetchMotion(
        term: String,
        artist: String,
        album: String?,
        storefront: String,
        type: String,
    ): CanvasArtwork? {
        return runCatching {
            var query = if (term.contains(artist, ignoreCase = true)) term else "$artist $term"
            if (!album.isNullOrBlank() && !query.contains(album, ignoreCase = true)) query = "$query $album"

            val searchUrl = "$AMP_BASE_URL/v1/catalog/$storefront/search"
            val response = getWithAuth(searchUrl) {
                parameter("term", query)
                parameter("types", type)
                parameter("limit", "10")
                parameter("extend", "editorialVideo")
                parameter("include", "albums")
            }
            if (response.status != HttpStatusCode.OK) return@runCatching null

            val root = response.body<JsonObject>()
            val results = root["results"]
                ?.jsonObject
                ?.get(type)
                ?.jsonObject
                ?.get("data")
                ?.jsonArray
                ?: return@runCatching null

            val scoredResults = results
                .mapNotNull { scoreAndFilterItem(it.jsonObject, term, artist, album) }
                .sortedByDescending { it.first }

            for ((score, obj) in scoredResults) {
                if (score < com.codetrio.spatialflow.data.sourcepool.TrackMatching.MIN_MATCH_SCORE) continue

                val attributes = obj["attributes"]?.jsonObject ?: continue
                val resultArtistName = attributes["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
                val itemType = obj["type"]?.jsonPrimitive?.contentOrNull

                val targetAlbumId = resolveAlbumId(obj, attributes, itemType)
                if (targetAlbumId == null) continue

                val ev = attributes["editorialVideo"]?.jsonObject
                if (ev != null) {
                    val videoUrls = extractEditorialVideoUrls(ev)
                    if (!videoUrls.animated.isNullOrBlank() || !videoUrls.animatedVertical.isNullOrBlank()) {
                        val name = attributes["name"]?.jsonPrimitive?.contentOrNull
                        val collName = attributes["collectionName"]?.jsonPrimitive?.contentOrNull
                        val resolvedAlbumName = if (itemType == "songs") collName else name
                        val artworkObj = attributes["artwork"]?.jsonObject
                        val artworkTemplate = artworkObj?.get("url")?.jsonPrimitive?.contentOrNull
                        val staticArtworkUrl = artworkTemplate?.replace("{w}", "1200")?.replace("{h}", "1200")?.replace("{f}", "jpg")
                        val video = videoUrls.animated ?: videoUrls.animatedVertical
                        return@runCatching CanvasArtwork(
                            name = name,
                            artist = resultArtistName,
                            albumId = targetAlbumId,
                            albumName = resolvedAlbumName,
                            static = staticArtworkUrl,
                            animated = video,
                            animatedVertical = videoUrls.animatedVertical ?: video,
                            videoUrl = video,
                            videoUrlVertical = videoUrls.animatedVertical ?: video
                        )
                    }
                }

                val fetched = fetchMotionArtwork(
                    albumId = targetAlbumId,
                    storefront = storefront,
                    fallbackArtist = resultArtistName,
                    titleOverride = if (itemType == "songs") attributes["name"]?.jsonPrimitive?.contentOrNull else null,
                    artistOverride = if (itemType == "songs") resultArtistName else null,
                )
                if (fetched != null) return@runCatching fetched
            }
            null
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e(TAG, "Error searching motion artwork for $term: ${it.message}")
        }.getOrNull()
    }

    private suspend fun fetchMotionArtwork(
        albumId: String,
        storefront: String,
        fallbackArtist: String?,
        titleOverride: String? = null,
        artistOverride: String? = null,
    ): CanvasArtwork? {
        return runCatching {
            val albumUrl = "$AMP_BASE_URL/v1/catalog/$storefront/albums/$albumId"
            val response = getWithAuth(albumUrl) {
                parameter("extend", "editorialVideo")
                parameter("include", "tracks")
            }
            if (response.status != HttpStatusCode.OK) return@runCatching null

            val root = response.body<JsonObject>()
            val data = root["data"]?.jsonArray
            if (data.isNullOrEmpty()) return@runCatching null

            val albumObj = data.firstOrNull()?.jsonObject ?: return@runCatching null
            val attributes = albumObj["attributes"]?.jsonObject
            val albumName = attributes?.get("name")?.jsonPrimitive?.contentOrNull ?: ""
            val artistName = attributes?.get("artistName")?.jsonPrimitive?.contentOrNull ?: fallbackArtist

            val finalTitle = titleOverride ?: albumName
            val finalArtist = artistOverride ?: artistName

            val ev = attributes?.get("editorialVideo")?.jsonObject
            if (ev != null) {
                val videoUrls = extractEditorialVideoUrls(ev)
                if (!videoUrls.animated.isNullOrBlank() || !videoUrls.animatedVertical.isNullOrBlank()) {
                    val artworkObj = attributes?.get("artwork")?.jsonObject
                    val artworkTemplate = artworkObj?.get("url")?.jsonPrimitive?.contentOrNull
                    val staticArtworkUrl = artworkTemplate?.replace("{w}", "1200")?.replace("{h}", "1200")?.replace("{f}", "jpg")
                    val video = videoUrls.animated ?: videoUrls.animatedVertical
                    return@runCatching CanvasArtwork(
                        name = finalTitle,
                        artist = finalArtist,
                        albumId = albumId,
                        albumName = albumName,
                        static = staticArtworkUrl,
                        animated = video,
                        animatedVertical = videoUrls.animatedVertical ?: video,
                        videoUrl = video,
                        videoUrlVertical = videoUrls.animatedVertical ?: video
                    )
                }
            }
            null
        }.getOrNull()
    }

    private fun scoreAndFilterItem(
        obj: JsonObject,
        term: String,
        artist: String,
        album: String?,
    ): Pair<Int, JsonObject>? {
        val attributes = obj["attributes"]?.jsonObject ?: return null
        val resultName = attributes["name"]?.jsonPrimitive?.contentOrNull ?: ""
        val resultArtistName = attributes["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
        val resultCollectionName = attributes["collectionName"]?.jsonPrimitive?.contentOrNull ?: ""

        val matchScore = com.codetrio.spatialflow.data.sourcepool.TrackMatching.score(
            wantedTitle = term,
            wantedArtists = if (artist.isNotBlank()) listOf(artist) else emptyList(),
            candidateTitle = resultName,
            candidateArtist = resultArtistName,
            wantedDurationMs = null,
            candidateDurationMs = null
        )

        if (matchScore < com.codetrio.spatialflow.data.sourcepool.TrackMatching.MIN_MATCH_SCORE) return null

        var score = matchScore

        if (!album.isNullOrBlank() && resultCollectionName.isNotBlank()) {
            val albumMatch = resultCollectionName.equals(album, ignoreCase = true)
            val albumFuzzy = resultCollectionName.contains(album, ignoreCase = true) ||
                album.contains(resultCollectionName, ignoreCase = true)
            score += when {
                albumMatch -> 20
                albumFuzzy -> 10
                else -> 0
            }
        }

        return score to obj
    }

    private fun resolveAlbumId(
        obj: JsonObject,
        attributes: JsonObject,
        itemType: String?,
    ): String? {
        if (itemType == "albums") return obj["id"]?.jsonPrimitive?.contentOrNull
        if (itemType != "songs") return null

        val relationships = obj["relationships"]?.jsonObject
        var albumId = relationships
            ?.get("albums")
            ?.jsonObject
            ?.get("data")
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("id")
            ?.jsonPrimitive
            ?.contentOrNull
            ?: attributes["collectionId"]?.jsonPrimitive?.contentOrNull

        if (albumId == null) {
            val url = attributes["url"]?.jsonPrimitive?.contentOrNull
            if (url != null) {
                val albumPart = url.substringAfter("/album/", "").substringBefore("?")
                val id = albumPart.substringAfterLast("/", "")
                if (id.isNotBlank() && id.all { it.isDigit() }) albumId = id
            }
        }
        return albumId
    }

    private data class EditorialVideoUrls(val animated: String?, val animatedVertical: String?)

    private fun extractEditorialVideoUrls(ev: JsonObject): EditorialVideoUrls {
        fun JsonObject.videoUrl(): String? =
            this["video"]?.jsonPrimitive?.contentOrNull
                ?: this["videoUrl"]?.jsonPrimitive?.contentOrNull
                ?: this["hlsUrl"]?.jsonPrimitive?.contentOrNull
                ?: this["url"]?.jsonPrimitive?.contentOrNull
                ?: this["streamUrl"]?.jsonPrimitive?.contentOrNull

        // Artist specific video keys from Apple Music Catalog
        val artistTall = ev["motionArtistTall3x4"]?.jsonObject?.videoUrl()
            ?: ev["motionArtistTall"]?.jsonObject?.videoUrl()
        val artistSquare = ev["motionArtistSquare1x1"]?.jsonObject?.videoUrl()
            ?: ev["motionArtistSquare"]?.jsonObject?.videoUrl()
        val artistFullscreen = ev["motionArtistFullscreen16x9"]?.jsonObject?.videoUrl()
            ?: ev["motionArtistFullscreen"]?.jsonObject?.videoUrl()
        val artistWide = ev["motionArtistWide16x9"]?.jsonObject?.videoUrl()
            ?: ev["motionArtistWide"]?.jsonObject?.videoUrl()

        // Album & Playlist video keys
        val raw = ev["motionDetailRaw"]?.jsonObject?.videoUrl()
            ?: ev["motionRaw"]?.jsonObject?.videoUrl()
        val square = ev["motionDetailSquare"]?.jsonObject?.videoUrl()
            ?: ev["motionSquare"]?.jsonObject?.videoUrl()
            ?: ev["motionSquareVideo1x1"]?.jsonObject?.videoUrl()
        val tall = ev["motionDetailTall"]?.jsonObject?.videoUrl()
            ?: ev["motionTall"]?.jsonObject?.videoUrl()
            ?: ev["motionTallVideo3x4"]?.jsonObject?.videoUrl()
            ?: ev["hero"]?.jsonObject?.videoUrl()
        val wide = ev["motionWideVideo21x9"]?.jsonObject?.videoUrl()
        val static = ev["motionDetailStatic"]?.jsonObject?.videoUrl()
        val direct = ev.videoUrl()

        // Priority resolution:
        // Regular/Square: square 1:1, artist square, raw, direct, tall, static
        val animated = square ?: artistSquare ?: raw ?: direct ?: tall ?: static
        // Vertical/Tall (for portrait 3:4 hero cards or fullscreen): tall 3:4, artist tall, artist square, artist fullscreen, tall, animated
        val animatedVertical = tall ?: artistTall ?: artistSquare ?: artistFullscreen ?: animated

        return EditorialVideoUrls(
            animated = animated,
            animatedVertical = animatedVertical
        )
    }
}
