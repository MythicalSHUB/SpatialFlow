package com.codetrio.spatialflow.data.network

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Unified, high-performance networking core for SpatialFlow.
 *
 * All OkHttp, Ktor, Coil, Media3, and NewPipe clients share:
 * - A single [ConnectionPool] for HTTP/2 multiplexing & TLS session reuse
 * - A single high-concurrency [Dispatcher] to prevent host queueing during parallel loads
 * - [FastFallbackDns] with stale-while-revalidate & parallel DoH fallback
 * - OkHttp 5.x Happy Eyeballs (`fastFallback(true)`) to eliminate IPv6 black-hole hangs
 */
object NetworkHub {

    private const val TAG = "NetworkHub"
    private const val HTTP_CACHE_SIZE_BYTES = 32L * 1024L * 1024L // 32 MB metadata/API cache
    private const val PREFS_NAME = "AppSettings"
    const val KEY_FAST_FALLBACK_DNS = "fast_fallback_dns_enabled"
    const val KEY_NETWORK_PREWARM = "network_prewarm_enabled"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var httpCache: Cache? = null

    @Volatile
    private var hasPreWarmed = false

    private val warmUpScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    val sharedConnectionPool: ConnectionPool = ConnectionPool(32, 5, TimeUnit.MINUTES)

    /** High-priority dispatcher reserved for playback, Media3 streaming, InnerTube, and NewPipe resolution. */
    val playbackDispatcher: Dispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 24
    }

    /** Separate dispatcher for Coil artwork, lyrics, canvas, and background API calls so they never starve playback. */
    val backgroundDispatcher: Dispatcher = Dispatcher().apply {
        maxRequests = 96
        maxRequestsPerHost = 24
    }

    val sharedDispatcher: Dispatcher
        get() = playbackDispatcher

    fun init(context: Context) {
        val app = context.applicationContext
        if (appContext != null) return
        synchronized(this) {
            if (appContext != null) return
            appContext = app
            val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            FastFallbackDns.enabled = prefs.getBoolean(KEY_FAST_FALLBACK_DNS, true)
            if (httpCache == null) {
                runCatching {
                    val cacheDir = File(app.cacheDir, "http_api_cache")
                    httpCache = Cache(cacheDir, HTTP_CACHE_SIZE_BYTES)
                }.onFailure {
                    Log.w(TAG, "Failed to initialize HTTP disk cache: ${it.message}")
                }
            }
        }
    }

    /**
     * Root OkHttpClient without disk cache — ideal for streaming, byte-range requests,
     * downloads, and deriving feature-specific clients via [newBuilder].
     */
    val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(FastFallbackDns)
            .connectionPool(sharedConnectionPool)
            .dispatcher(playbackDispatcher)
            .fastFallback(true)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .pingInterval(25, TimeUnit.SECONDS)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Dedicated Coil image-loading client: shares [sharedConnectionPool] & [FastFallbackDns],
     * uses [backgroundDispatcher] so artwork grids never queue behind or block playback,
     * and omits OkHttp's disk cache because Coil manages its own 128 MB DiskCache.
     */
    val imageClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .dispatcher(backgroundDispatcher)
            .cache(null)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Shared API/Metadata OkHttpClient with 32 MB HTTP disk cache attached on [backgroundDispatcher].
     */
    val apiClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .dispatcher(backgroundDispatcher)
            .apply { httpCache?.let { cache(it) } }
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Hardened TLS-only, no-redirect client for security-sensitive endpoints (e.g. LivePresence, token exchange).
     */
    val strictNoRedirectClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun newBuilder(): OkHttpClient.Builder = baseClient.newBuilder()

    fun newApiBuilder(): OkHttpClient.Builder = apiClient.newBuilder()

    fun isFastFallbackDnsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FAST_FALLBACK_DNS, true)

    fun setFastFallbackDnsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FAST_FALLBACK_DNS, enabled).apply()
        FastFallbackDns.enabled = enabled
    }

    fun isPreWarmEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NETWORK_PREWARM, true)

    fun setPreWarmEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NETWORK_PREWARM, enabled).apply()
    }

    fun activeConnectionCount(): Int = sharedConnectionPool.connectionCount()

    fun idleConnectionCount(): Int = sharedConnectionPool.idleConnectionCount()

    fun getHttpCacheSizeBytes(): Long = runCatching { httpCache?.size() ?: 0L }.getOrDefault(0L)

    fun clearHttpCache(): Boolean = runCatching {
        httpCache?.evictAll()
        true
    }.getOrDefault(false)

    /**
     * Pre-resolves hot DNS hostnames and opens warm HTTP/2+TLS sockets in the background
     * so the user's first search, artwork load, or track tap skips TCP/TLS handshake latency.
     */
    fun preWarmHotHosts(extraUrls: List<String> = emptyList(), force: Boolean = false) {
        if (!force) {
            val preWarmAllowed = appContext?.let { isPreWarmEnabled(it) } ?: true
            if (!preWarmAllowed || hasPreWarmed) return
        }
        hasPreWarmed = true

        warmUpScope.launch {
            val configuredUrls = buildList {
                add(BuildConfig.MUZO_DATA_API_URL)
                add(BuildConfig.COMMUNITY_GATEWAY_URL)
                add(BuildConfig.SOURCE_PROVIDER_URL)
                add(BuildConfig.LIVE_API_URL)
                addAll(extraUrls)
            }
            val configuredHosts = configuredUrls.mapNotNull { raw ->
                val trimmed = raw.trim()
                if (trimmed.isBlank()) null
                else runCatching { URI(trimmed).host }.getOrNull()?.takeIf { it.isNotBlank() }
            }

            val hotHosts = (listOf(
                "www.youtube.com",
                "music.youtube.com",
                "youtubei.googleapis.com",
                "i.ytimg.com",
                "lh3.googleusercontent.com",
                "api.deezer.com",
                "api.tidal.com",
                "www.qobuz.com"
            ) + configuredHosts).distinct()

            FastFallbackDns.preResolve(hotHosts)

            val warmUrls = listOf(
                "https://www.youtube.com/generate_204",
                "https://music.youtube.com/generate_204",
                "https://youtubei.googleapis.com/generate_204"
            )

            coroutineScope {
                warmUrls.forEach { url ->
                    launch {
                        runCatching {
                            imageClient.newCall(
                                Request.Builder().url(url).head().build()
                            ).execute().close()
                        }
                    }
                }
            }
            Log.d(TAG, "Pre-warmed ${hotHosts.size} DNS hosts and YouTube HTTP/2 sockets")
        }
    }

    private val GOOGLEVIDEO_EXPIRE_REGEX = Regex("[?&]expire=(\\d+)")

    fun extractStreamExpiryMs(url: String, defaultTtlMs: Long = 6 * 60 * 60 * 1000L): Long {
        val now = System.currentTimeMillis()
        val maxExpiry = now + defaultTtlMs
        val expireSec = GOOGLEVIDEO_EXPIRE_REGEX.find(url)?.groupValues?.getOrNull(1)?.toLongOrNull()
            ?: return maxExpiry
        return minOf(maxExpiry, (expireSec * 1000L) - 30_000L)
    }

    fun isStreamUrlExpiring(url: String, bufferMs: Long = 30_000L): Boolean {
        val expireSec = GOOGLEVIDEO_EXPIRE_REGEX.find(url)?.groupValues?.getOrNull(1)?.toLongOrNull()
            ?: return false
        return (expireSec * 1000L) <= System.currentTimeMillis() + bufferMs
    }

    fun extractErrorSnippet(response: okhttp3.Response, maxChars: Int = 240): String =
        runCatching {
            response.body.string()
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim()
                .take(maxChars)
        }.getOrDefault("")
}

suspend fun OkHttpClient.executeSuspended(request: Request): okhttp3.Response =
    kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation {
            try {
                call.cancel()
            } catch (_: Exception) {
            }
        }
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                if (continuation.isActive) {
                    continuation.resumeWith(Result.failure(e))
                }
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                if (continuation.isActive) {
                    continuation.resumeWith(Result.success(response))
                } else {
                    response.close()
                }
            }
        })
    }
