package com.codetrio.spatialflow.data.sourcepool.adaptive

import android.os.SystemClock
import androidx.annotation.DrawableRes
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.network.FastFallbackDns
import com.codetrio.spatialflow.data.sourcepool.extensions.SpatialAddonRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

/**
 * Diagnostic target representing a candidate lossless/audio stream provider.
 * Note: Never contains public URLs for display to avoid exposing sensitive endpoints.
 */
data class ProviderEndpoint(
    val id: String,
    val providerId: String,
    val groupName: String,
    val displayName: String,
    val qualityLabel: String,
    val rawUrl: String,
    @DrawableRes val iconRes: Int,
    val isAddon: Boolean = false,
    val isChild: Boolean = false
) {
    val isConfigured: Boolean
        get() = rawUrl.isNotBlank() && (rawUrl.startsWith("http://") || rawUrl.startsWith("https://"))
}

/**
 * Health verdicts for provider diagnostics.
 */
enum class HealthVerdict {
    IDLE,
    PENDING,
    LIVE,
    RATE_LIMITED,
    DEAD,
    NOT_CONFIGURED
}

/**
 * Detailed diagnostic telemetry for an endpoint probe.
 */
data class ProviderPingResult(
    val endpoint: ProviderEndpoint,
    val verdict: HealthVerdict = HealthVerdict.IDLE,
    val latencyMs: Long? = null,
    val httpCode: Int? = null,
    val exactError: String? = null,
    val rawException: String? = null,
    val lastPingTimestamp: Long = 0L,
    val httpStatusMessage: String? = null
)

/**
 * Engine for active real-time health probing and latency benchmarking.
 */
object ProviderHealthChecker {

    private val probeClient: OkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    /**
     * Gathers all candidate endpoints grouped cleanly by provider.
     * Deduplicates mirror endpoints against primary endpoints.
     */
    fun getAllEndpoints(): List<ProviderEndpoint> {
        val list = mutableListOf<ProviderEndpoint>()

        // 1. Monochrome Group
        val monochromePrimaryUrl = BuildConfig.MONOCHROME_API_URL.trim()
        list.add(
            ProviderEndpoint(
                id = "monochrome_primary",
                providerId = "monochrome",
                groupName = "Monochrome",
                displayName = "Monochrome (Primary)",
                qualityLabel = "Lossless FLAC & Hi-Res Stream",
                rawUrl = monochromePrimaryUrl,
                iconRes = R.drawable.ic_monochrome
            )
        )

        // Deduplicate mirrors against primary
        val mirrors = AdaptiveEndpointRegistry.parseCandidateUrls(BuildConfig.MONOCHROME_MIRRORS)
            .filter { it.trim().trimEnd('/') != monochromePrimaryUrl.trimEnd('/') }

        mirrors.forEachIndexed { index, mirrorUrl ->
            list.add(
                ProviderEndpoint(
                    id = "monochrome_mirror_${index + 1}",
                    providerId = "monochrome",
                    groupName = "Monochrome",
                    displayName = "Monochrome (Mirror ${index + 1})",
                    qualityLabel = "Failover Mirror Cluster",
                    rawUrl = mirrorUrl,
                    iconRes = R.drawable.ic_monochrome,
                    isChild = true
                )
            )
        }

        // 2. Muzo Group
        list.add(
            ProviderEndpoint(
                id = "muzo_mls",
                providerId = "kouzu",
                groupName = "Muzo",
                displayName = "Muzo Stream (MLS)",
                qualityLabel = "Direct Track Match FLAC",
                rawUrl = BuildConfig.MUZO_API_URL.trim(),
                iconRes = R.drawable.ic_muzo,
                isChild = false
            )
        )
        list.add(
            ProviderEndpoint(
                id = "muzo_data",
                providerId = "muzo",
                groupName = "Muzo",
                displayName = "Muzo Data API",
                qualityLabel = "Studio FLAC & Canvas Metadata",
                rawUrl = BuildConfig.MUZO_DATA_API_URL.trim(),
                iconRes = R.drawable.ic_muzo,
                isChild = true
            )
        )

        // Muzo CDN Workers from local.properties
        val muzoCdns = AdaptiveEndpointRegistry.parseCandidateUrls(BuildConfig.MUZO_CDN_URLS)
        muzoCdns.forEachIndexed { index, cdnUrl ->
            list.add(
                ProviderEndpoint(
                    id = "muzo_cdn_${index + 1}",
                    providerId = "muzo",
                    groupName = "Muzo",
                    displayName = "Muzo Audio CDN #${index + 1}",
                    qualityLabel = "High-Speed Stream Node",
                    rawUrl = cdnUrl,
                    iconRes = R.drawable.ic_muzo,
                    isChild = true
                )
            )
        }

        // 3. Deezer Group
        list.add(
            ProviderEndpoint(
                id = "deezer_gateway",
                providerId = "deezer",
                groupName = "Deezer",
                displayName = "Deezer Gateway",
                qualityLabel = "Track Catalog & Resolution",
                rawUrl = BuildConfig.DEEZER_GATEWAY_URL.trim(),
                iconRes = R.drawable.ic_deezer,
                isChild = false
            )
        )
        list.add(
            ProviderEndpoint(
                id = "deezer_media",
                providerId = "deezer",
                groupName = "Deezer",
                displayName = "Deezer Media CDN",
                qualityLabel = "16-bit 44.1kHz CD FLAC Audio",
                rawUrl = BuildConfig.DEEZER_MEDIA_URL.trim(),
                iconRes = R.drawable.ic_deezer,
                isChild = true
            )
        )
        if (BuildConfig.DEEZER_API_URL.isNotBlank()) {
            list.add(
                ProviderEndpoint(
                    id = "deezer_api",
                    providerId = "deezer",
                    groupName = "Deezer",
                    displayName = "Deezer Core API",
                    qualityLabel = "Official Metadata & Search",
                    rawUrl = BuildConfig.DEEZER_API_URL.trim(),
                    iconRes = R.drawable.ic_deezer,
                    isChild = true
                )
            )
        }

        // 4. Tidal & Qobuz Group
        list.add(
            ProviderEndpoint(
                id = "tidal_api",
                providerId = "tidal",
                groupName = "Tidal & Qobuz",
                displayName = "Tidal",
                qualityLabel = "Hi-Fi & Master FLAC Audio",
                rawUrl = BuildConfig.TIDAL_API_URL.trim(),
                iconRes = R.drawable.ic_tidal
            )
        )
        list.add(
            ProviderEndpoint(
                id = "qobuz_api",
                providerId = "qobuz",
                groupName = "Tidal & Qobuz",
                displayName = "Qobuz",
                qualityLabel = "24-bit / 192kHz Studio Hi-Res",
                rawUrl = BuildConfig.QOBUZ_API_URL.trim(),
                iconRes = R.drawable.ic_qobuz
            )
        )

        // 5. JioSaavn Group
        list.add(
            ProviderEndpoint(
                id = "jiosaavn",
                providerId = "saavn",
                groupName = "JioSaavn",
                displayName = "JioSaavn",
                qualityLabel = "320 kbps High-Bitrate AAC",
                rawUrl = BuildConfig.JIOSAAVN_API_URL.trim(),
                iconRes = R.drawable.ic_saavan
            )
        )

        // 6. Platform & Metadata Services Group
        list.add(
            ProviderEndpoint(
                id = "community_gateway",
                providerId = "gateway",
                groupName = "Platform & Metadata",
                displayName = "Community Gateway",
                qualityLabel = "Live Source Discovery Feed",
                rawUrl = BuildConfig.COMMUNITY_GATEWAY_URL.trim(),
                iconRes = R.drawable.ic_archivetune
            )
        )
        if (BuildConfig.SOURCE_PROVIDER_URL.isNotBlank()) {
            list.add(
                ProviderEndpoint(
                    id = "source_provider_archive",
                    providerId = "gateway",
                    groupName = "Platform & Metadata",
                    displayName = "Archive Source Pool",
                    qualityLabel = "Community High-Fidelity Catalog",
                    rawUrl = BuildConfig.SOURCE_PROVIDER_URL.trim(),
                    iconRes = R.drawable.ic_archivetune,
                    isChild = true
                )
            )
        }
        list.add(
            ProviderEndpoint(
                id = "paxsenix_lyrics",
                providerId = "paxsenix",
                groupName = "Platform & Metadata",
                displayName = "Paxsenix Lyrics",
                qualityLabel = "Synchronized Lyrics Service",
                rawUrl = BuildConfig.PAXSENIX_API_URL.trim(),
                iconRes = R.drawable.ic_archivetune,
                isChild = true
            )
        )

        // 7. Installed Extensions Group (if any)
        try {
            val addons = SpatialAddonRepository.installedAddons.value
            addons.filter { it.isEnabled && it.baseUrl.isNotBlank() }.forEach { addon ->
                list.add(
                    ProviderEndpoint(
                        id = "addon_${addon.id}",
                        providerId = "addon_${addon.id}",
                        groupName = "Installed Extensions",
                        displayName = addon.name,
                        qualityLabel = "Community Extension Provider",
                        rawUrl = addon.baseUrl.trim(),
                        iconRes = R.drawable.ic_archivetune,
                        isAddon = true
                    )
                )
            }
        } catch (_: Throwable) {}

        return list
    }

    /**
     * Executes a non-blocking live diagnostic probe against a single endpoint.
     */
    suspend fun pingEndpoint(endpoint: ProviderEndpoint): ProviderPingResult = withContext(Dispatchers.IO) {
        if (!endpoint.isConfigured) {
            return@withContext ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.NOT_CONFIGURED,
                exactError = "Endpoint is not configured in local.properties or BuildConfig.",
                lastPingTimestamp = System.currentTimeMillis()
            )
        }

        val targetUrl = when {
            endpoint.providerId == "tidal" && endpoint.rawUrl.endsWith("/v1") -> "${endpoint.rawUrl.trimEnd('/')}/ping"
            endpoint.id == "muzo_data" -> "${endpoint.rawUrl.trimEnd('/')}/api/v1/health"
            endpoint.providerId == "gateway" -> "${endpoint.rawUrl.trimEnd('/')}/api/status"
            else -> endpoint.rawUrl
        }

        val startTime = SystemClock.elapsedRealtime()

        // 1. Try HEAD first
        var request = Request.Builder()
            .url(targetUrl)
            .head()
            .header("User-Agent", "SpatialFlow/2.0 HealthProbe")
            .header("Accept", "*/*")
            .build()

        try {
            var response = probeClient.newCall(request).execute()

            // If 405 Method Not Allowed or 403 on HEAD, try a lightweight GET with Range
            if (response.code == 405 || (response.code == 403 && targetUrl.contains("api", ignoreCase = true))) {
                response.close()
                request = Request.Builder()
                    .url(targetUrl)
                    .get()
                    .header("User-Agent", "SpatialFlow/2.0 HealthProbe")
                    .header("Accept", "*/*")
                    .header("Range", "bytes=0-256")
                    .build()
                response = probeClient.newCall(request).execute()
            }

            // If still 405 (e.g. Deezer Media CDN), attempt OPTIONS preflight
            if (response.code == 405) {
                response.close()
                request = Request.Builder()
                    .url(targetUrl)
                    .method("OPTIONS", null)
                    .header("User-Agent", "SpatialFlow/2.0 HealthProbe")
                    .header("Accept", "*/*")
                    .build()
                response = probeClient.newCall(request).execute()
            }

            val elapsedMs = (SystemClock.elapsedRealtime() - startTime).coerceAtLeast(1L)
            val code = response.code
            val message = response.message
            response.close()

            val isQobuzActive = endpoint.providerId == "qobuz" && code == 400
            val isLive = (code in 200..399) || isQobuzActive

            when {
                isLive -> {
                    AdaptiveEndpointRegistry.noteSuccess(endpoint.providerId, endpoint.rawUrl, elapsedMs)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.LIVE,
                        latencyMs = elapsedMs,
                        httpCode = if (isQobuzActive) 200 else code,
                        httpStatusMessage = if (isQobuzActive) "OK (Active API)" else message,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 429 -> {
                    val err = "HTTP 429: Too Many Requests (Rate limit active. Cooldown triggered in adaptive engine)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.RATE_LIMITED,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 401 -> {
                    val err = "HTTP 401: Unauthorized (API credentials or authorization token required)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 403 -> {
                    val err = "HTTP 403: Forbidden (Request blocked by Cloudflare challenge or access restrictions)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 404 -> {
                    val err = "HTTP 404: Not Found (Endpoint route does not exist on remote host)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 500 -> {
                    val err = "HTTP 500: Internal Server Error (Remote service crashed while processing request)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 502 -> {
                    val err = "HTTP 502: Bad Gateway (Upstream server is unreachable or returned an invalid response)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 503 -> {
                    val err = "HTTP 503: Service Unavailable (Server is overloaded or undergoing maintenance)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                code == 504 -> {
                    val err = "HTTP 504: Gateway Timeout (Upstream service timed out)."
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
                else -> {
                    val err = "HTTP $code: ${message.ifBlank { "Unexpected server status code" }}"
                    AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, code, err)
                    ProviderPingResult(
                        endpoint = endpoint,
                        verdict = HealthVerdict.DEAD,
                        latencyMs = elapsedMs,
                        httpCode = code,
                        httpStatusMessage = message,
                        exactError = err,
                        lastPingTimestamp = System.currentTimeMillis()
                    )
                }
            }
        } catch (e: UnknownHostException) {
            val err = "DNS Failure: Unable to resolve host. The domain may be offline, dead, or blocked by ISP."
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        } catch (e: SocketTimeoutException) {
            val err = "Connection Timeout: Server failed to connect or respond within 5000ms."
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        } catch (e: ConnectException) {
            val err = "Connection Refused: Remote host rejected connection (port closed or machine offline)."
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        } catch (e: SSLHandshakeException) {
            val err = "SSL/TLS Error: Certificate expired, invalid hostname, or peer aborted handshake."
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        } catch (e: SSLException) {
            val err = "SSL Error: ${e.localizedMessage ?: "Encrypted transport negotiation failed."}"
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        } catch (e: IOException) {
            val err = "Network Error: ${e.localizedMessage ?: e.javaClass.simpleName}"
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            val err = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "Diagnostic check failed."}"
            AdaptiveEndpointRegistry.noteFailure(endpoint.providerId, endpoint.rawUrl, -1, err)
            ProviderPingResult(
                endpoint = endpoint,
                verdict = HealthVerdict.DEAD,
                exactError = err,
                rawException = e.toString(),
                lastPingTimestamp = System.currentTimeMillis()
            )
        }
    }

    /**
     * Pings all endpoints concurrently and returns all results.
     */
    suspend fun pingAll(endpoints: List<ProviderEndpoint>): List<ProviderPingResult> = withContext(Dispatchers.IO) {
        endpoints.map { endpoint ->
            async { pingEndpoint(endpoint) }
        }.awaitAll()
    }
}
