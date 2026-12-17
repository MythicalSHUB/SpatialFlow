package com.codetrio.spatialflow.data.innertube

import android.content.Context
import com.codetrio.spatialflow.BuildConfig
import com.codetrio.spatialflow.data.network.NetworkHub
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.models.YouTubeLocale
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Unified, single-source-of-truth InnerTubeX runtime host for SpatialFlow.
 *
 * Owns the shared Ktor [HttpClient], [InnerTube] session/locale state, [YouTubeCipherService]
 * (QuackJS), [RemotePlayerConfigStore], and [InnerTubeExtractor].
 */
object InnerTubeBase {

    private const val TAG = "InnerTubeBase"
    private const val PLAYER_CONFIG_URL =
        "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
    private const val WARM_DELAY_MS = 1_500L
    private const val PREF_CACHE_TTL_MS = 2_000L

    @Volatile
    var debugLogging: Boolean = BuildConfig.DEBUG

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var playerConfigPrefs: android.content.SharedPreferences? = null

    @Volatile
    private var poTokens: TokenProvider? = null

    @Volatile
    private var cachedPrefs: Triple<String, Boolean, Boolean> = Triple("High", false, true)

    @Volatile
    private var cachedPrefsAtMs: Long = 0L

    private var warmupJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sessionGeneration = MutableStateFlow(0)
    val sessionGeneration: StateFlow<Int> = _sessionGeneration.asStateFlow()

    val okHttpClient: OkHttpClient by lazy {
        NetworkHub.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine { preconfigured = okHttpClient }
            install(ContentNegotiation) {
                json(NetworkHub.defaultJson)
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 20_000
            }
            expectSuccess = false
        }
    }

    val logger = InnerTubeLogger { event ->
        if (event.level == InnerTubeLogLevel.DEBUG && !debugLogging) return@InnerTubeLogger
        val details = if (event.details.isEmpty()) "" else event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
        val line = "ITX ${event.tag}: ${event.message}$details"
        if (event.level == InnerTubeLogLevel.INFO || event.level == InnerTubeLogLevel.DEBUG) {
            AppTrackLog.d(TAG, line)
        } else {
            AppTrackLog.w(TAG, line)
        }
    }

    private val tokenProvider = object : TokenProvider {
        override val capabilities: TokenProviderCapabilities
            get() = poTokens?.capabilities ?: TokenProviderCapabilities(providers = emptySet(), usesWebView = false)

        override suspend fun getPoToken(videoId: String, visitorData: String, cookie: String?): PoTokenResult? =
            poTokens?.getPoToken(videoId, visitorData, cookie)

        override suspend fun close() {
            poTokens?.close()
        }
    }

    private val playerConfigRepo = object : PlayerConfigRepository {
        override val enabled: Boolean get() = playerConfigPrefs != null
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = playerConfigPrefs?.getString("json", null).orEmpty()
            set(value) { playerConfigPrefs?.edit()?.putString("json", value)?.apply() }
        override var cachedAtMs: Long
            get() = playerConfigPrefs?.getLong("cached_at_ms", 0L) ?: 0L
            set(value) { playerConfigPrefs?.edit()?.putLong("cached_at_ms", value)?.apply() }
        override var cachedSourceUrl: String
            get() = playerConfigPrefs?.getString("source_url", null).orEmpty()
            set(value) { playerConfigPrefs?.edit()?.putString("source_url", value)?.apply() }
        override var cachedEtag: String
            get() = playerConfigPrefs?.getString("etag", null).orEmpty()
            set(value) { playerConfigPrefs?.edit()?.putString("etag", value)?.apply() }
    }

    val innerTube: InnerTube by lazy { InnerTube(httpClient, logger = logger) }
    val remoteStore: RemotePlayerConfigStore by lazy { RemotePlayerConfigStore(httpClient, playerConfigRepo, logger) }
    val cipherService: YouTubeCipherService by lazy { YouTubeCipherService(httpClient, remoteStore, logger) }
    val extractor: InnerTubeExtractor by lazy {
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(httpClient, innerTube, remoteStore, logger),
            cipherService = cipherService,
            innerTube = innerTube,
            tokenProvider = tokenProvider,
            logger = logger,
        )
    }

    val isInitialized: Boolean
        get() = playerConfigPrefs != null

    fun getAppContext(): Context? = appContext

    fun getStreamPreferencesSnapshot(): Triple<String, Boolean, Boolean> {
        val now = BitChordCompat.nowMs()
        if (now - cachedPrefsAtMs < PREF_CACHE_TTL_MS) return cachedPrefs
        val prefs = appContext?.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        val snapshot = Triple(
            prefs?.getString("audio_quality", "High") ?: "High",
            prefs?.getBoolean("data_saver", false) ?: false,
            prefs?.getBoolean("force_opus", true) ?: true,
        )
        cachedPrefs = snapshot
        cachedPrefsAtMs = now
        return snapshot
    }

    fun launchIo(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    val cookie: String?
        get() = innerTube.cookie

    val delegatedSessionId: String?
        get() = innerTube.sessionSnapshot().delegatedSessionId

    val visitorData: String?
        get() = innerTube.visitorData

    fun init(context: Context, poTokenProvider: TokenProvider? = null) {
        val app = context.applicationContext
        appContext = app
        playerConfigPrefs = app.getSharedPreferences("innertubex_player_config", Context.MODE_PRIVATE)
        if (poTokenProvider != null) {
            poTokens = poTokenProvider
        }

        val appPrefs = app.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        val savedCookie = appPrefs.getString("yt_cookies", null)
        val savedPageId = appPrefs.getString("yt_page_id", null)?.takeIf { it.isNotBlank() }
        syncRegion(YtmRegionManager.getRegionCode(app), isOverride = isRegionOverrideActive(app))
        syncSession(cookie = savedCookie, pageId = savedPageId, visitorData = innerTube.visitorData)

        warm(WARM_DELAY_MS)
    }

    @Volatile
    private var authFallbackBlockedCookie: String? = null

    fun syncSession(
        cookie: String?,
        pageId: String?,
        visitorData: String? = innerTube.visitorData,
        useLoginForBrowse: Boolean = !cookie.isNullOrBlank(),
        force: Boolean = false,
    ) {
        val rawCookie = cookie?.takeIf { it.isNotBlank() }
        val cleanCookie = if (!force && rawCookie != null && rawCookie == authFallbackBlockedCookie) null else rawCookie
        val cleanPageId = if (cleanCookie != null) pageId?.takeIf { it.isNotBlank() } else null
        val effectiveUseLogin = useLoginForBrowse && cleanCookie != null
        val snap = innerTube.sessionSnapshot()
        if (!force &&
            snap.cookie == cleanCookie &&
            snap.delegatedSessionId == cleanPageId &&
            snap.visitorData == visitorData &&
            snap.useLoginForBrowse == effectiveUseLogin
        ) {
            return
        }
        if (force || rawCookie != authFallbackBlockedCookie) {
            authFallbackBlockedCookie = null
        }
        innerTube.replaceSession(
            cookie = cleanCookie,
            visitorData = visitorData,
            dataSyncId = innerTube.dataSyncId,
            authUser = innerTube.authUser,
            useLoginForBrowse = effectiveUseLogin,
            delegatedSessionId = cleanPageId,
        )
        _sessionGeneration.update { it + 1 }
    }

    suspend fun <T> withAnonymousFallbackOnAuthError(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val activeCookie = innerTube.cookie
            if (activeCookie.isNullOrBlank() || !isLikelyAuthFailure(e)) throw e
            AppTrackLog.w(TAG, "InnerTube auth error with active cookie (${e.message}); falling back to anonymous browse")
            authFallbackBlockedCookie = activeCookie
            innerTube.replaceSession(
                cookie = null,
                visitorData = innerTube.visitorData,
                dataSyncId = null,
                authUser = innerTube.authUser,
                useLoginForBrowse = false,
                delegatedSessionId = null,
            )
            _sessionGeneration.update { it + 1 }
            block()
        }
    }

    private fun isLikelyAuthFailure(error: Throwable): Boolean {
        val msg = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")
        return msg.contains("401") ||
            msg.contains("403") ||
            msg.contains("UNAUTHENTICATED", ignoreCase = true) ||
            msg.contains("LOGIN_REQUIRED", ignoreCase = true) ||
            msg.contains("Sign in", ignoreCase = true)
    }

    fun syncRegion(regionCode: String, isOverride: Boolean = isRegionOverrideActive(appContext)) {
        val gl = regionCode.trim().uppercase(Locale.ROOT).ifBlank { "US" }
        val hl = Locale.getDefault().toLanguageTag().substringBefore('-').ifBlank { "en" }
        innerTube.locale = YouTubeLocale(gl = gl, hl = hl)
        innerTube.regionOverrideActive = isOverride
    }

    fun onRegionChanged(regionCode: String, isOverride: Boolean) {
        syncRegion(regionCode, isOverride)
        innerTube.visitorData = null
        _sessionGeneration.update { it + 1 }
        if (isInitialized) warm(0L)
    }

    fun warm(delayMs: Long = WARM_DELAY_MS) {
        warmupJob?.cancel()
        warmupJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            val start = BitChordCompat.nowMs()
            runCatching {
                extractor.prewarm()
            }.onFailure { if (it is CancellationException) throw it }
                .onFailure { AppTrackLog.w(TAG, "InnerTubeX warm-up failed: ${it.message}") }
                .onSuccess { AppTrackLog.d(TAG, "InnerTubeX warmed in ${BitChordCompat.nowMs() - start}ms") }
        }
    }

    private fun isRegionOverrideActive(context: Context?): Boolean {
        val ctx = context ?: return false
        val raw = ctx.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
            .getString(YtmRegionManager.KEY_YTM_REGION, YtmRegionManager.REGION_SYSTEM)
        return !raw.isNullOrBlank() && raw != YtmRegionManager.REGION_SYSTEM
    }
}
