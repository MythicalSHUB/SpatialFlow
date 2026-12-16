package com.codetrio.spatialflow.service.live

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class LivePresenceStatus {
    DISABLED,
    ACTIVE,
    IDLE
}

data class ActiveListenersData(
    val totalListeners: Int,
    val updatedAt: String,
    val locations: List<LiveLocation>
)

data class LiveLocation(
    val city: String?,
    val region: String?,
    val country: String?,
    val countryCode: String?,
    val count: Int
)

/**
 * Lightweight, battery-efficient manager for SpatialFlow Live listener-presence tracking.
 * Connects to the Cloudflare Worker live presence API over hardened TLS 1.2/1.3.
 *
 * Enforces:
 * - Immediate initial heartbeat on eligible session start
 * - Recurring heartbeats every 120 seconds (2 minutes) during active playback
 * - Debounced stop (20s) preventing duplicate heartbeats/stops on track transitions or brief buffering
 * - Concurrency protection preventing multiple in-flight requests or duplicate timers
 * - Bounded retries with exponential backoff on recoverable errors (no rapid retry storms)
 * - Persistent installation ID & persistent session ID surviving service recreation
 */
class SpatialFlowLiveManager(private val context: Context) {

    companion object {
        private const val TAG = "SpatialFlowLive"
        private const val PREFS_NAME = "spatialflow_live"
        private const val KEY_ENABLED = "spatialflow_live_enabled"
        private const val KEY_INSTALLATION_ID = "installation_id"
        private const val KEY_SESSION_ID = "session_id"
        private val BASE_URL: String
            get() = BuildConfig.LIVE_API_URL.trim().trimEnd('/')

        fun isConfigured(): Boolean = BASE_URL.isNotBlank()

        // Heartbeat every 120 seconds (2 minutes) while playback is actively progressing
        const val HEARTBEAT_INTERVAL_MS = 120_000L

        // 20-second debounce to smooth over track transitions, stream resolution, and audio focus interruptions
        const val STOP_DEBOUNCE_MS = 20_000L

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val USER_AGENT = "SpatialFlow/${BuildConfig.VERSION_NAME} (Android; LivePresence)"
        private val UUID_REGEX = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)

        /**
         * Hardened OkHttpClient enforcing TLS 1.2/1.3, safe timeouts, and redirect restrictions.
         */
        val secureHttpClient: OkHttpClient by lazy {
            com.codetrio.spatialflow.data.network.NetworkHub.strictNoRedirectClient
        }

        private val _liveStatus = MutableStateFlow(LivePresenceStatus.IDLE)
        val liveStatus: StateFlow<LivePresenceStatus> = _liveStatus.asStateFlow()

        @Volatile
        var activeInstance: SpatialFlowLiveManager? = null
            private set

        fun isValidUUID(uuid: String?): Boolean {
            return !uuid.isNullOrBlank() && UUID_REGEX.matches(uuid)
        }

        fun buildSecureRequest(url: String): Request.Builder {
            return Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
        }

        fun isPresenceEnabled(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return prefs.getBoolean(KEY_ENABLED, true)
        }

        fun setPresenceEnabled(context: Context, enabled: Boolean) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
            activeInstance?.onPresenceSettingChanged(enabled) ?: run {
                _liveStatus.value = if (enabled) LivePresenceStatus.IDLE else LivePresenceStatus.DISABLED
            }
        }

        /**
         * Pings Cloudflare Worker GET /health to verify API connectivity.
         */
        suspend fun checkHealth(): Boolean = withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext false
            try {
                val request = buildSecureRequest("$BASE_URL/health")
                    .get()
                    .build()

                secureHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext false
                    val body = response.body.string()
                    org.json.JSONObject(body).optBoolean("ok", false)
                }
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Fetches live listener counts and active regions from Cloudflare Worker GET /v1/listeners/active.
         */
        suspend fun fetchActiveListeners(): Result<ActiveListenersData> = withContext(Dispatchers.IO) {
            if (!isConfigured()) {
                return@withContext Result.failure(IllegalStateException("Live API URL not configured"))
            }
            try {
                val request = buildSecureRequest("$BASE_URL/v1/listeners/active")
                    .get()
                    .build()

                secureHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP ${response.code}"))
                    }

                    val bodyString = response.body.string()
                    val json = org.json.JSONObject(bodyString)
                    val count = json.optInt("activeListeners", 0)
                    val updatedAt = json.optString("updatedAt", "")
                    val locationsJson = json.optJSONArray("locations")
                    val list = mutableListOf<LiveLocation>()

                    if (locationsJson != null) {
                        for (i in 0 until locationsJson.length()) {
                            val item = locationsJson.optJSONObject(i) ?: continue
                            list.add(
                                LiveLocation(
                                    city = item.optString("city").takeIf { it.isNotBlank() && it != "null" },
                                    region = item.optString("region").takeIf { it.isNotBlank() && it != "null" },
                                    country = item.optString("country").takeIf { it.isNotBlank() && it != "null" },
                                    countryCode = item.optString("countryCode").takeIf { it.isNotBlank() && it != "null" },
                                    count = item.optInt("count", 0)
                                )
                            )
                        }
                    }

                    Result.success(ActiveListenersData(totalListeners = count, updatedAt = updatedAt, locations = list))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val installationId: String by lazy { getOrCreateInstallationId() }
    @Volatile var currentSessionId: String? = null
        internal set
    @Volatile var isAudioPlaying = false
        internal set
    @Volatile var lastHeartbeatTimestampMs: Long = 0L
        internal set

    private val isHeartbeatInFlight = AtomicBoolean(false)
    private val isStopInFlight = AtomicBoolean(false)
    @Volatile private var lastStoppedSessionId: String? = null

    private var heartbeatJob: Job? = null
    private var stopJob: Job? = null

    init {
        synchronized(Companion) {
            activeInstance?.let { oldInstance ->
                if (oldInstance !== this) {
                    oldInstance.cleanupInternal(sendStopCall = false)
                }
            }
            activeInstance = this
        }

        // Restore active session if the service was recreated during ongoing playback
        val savedSessionId = getSavedSessionId()
        if (savedSessionId != null && isValidUUID(savedSessionId)) {
            currentSessionId = savedSessionId
        }

        val enabled = isPresenceEnabled(context)
        _liveStatus.value = if (enabled) LivePresenceStatus.IDLE else LivePresenceStatus.DISABLED
    }

    /**
     * Called when audio playback starts or resumes.
     */
    fun onPlaybackStarted() {
        isAudioPlaying = true

        if (!isPresenceEnabled(context)) {
            _liveStatus.value = LivePresenceStatus.DISABLED
            return
        }

        // Cancel pending stop debounce since playback is actively progressing
        stopJob?.cancel()
        stopJob = null

        _liveStatus.value = LivePresenceStatus.ACTIVE

        // Prevent duplicate loops if heartbeat scheduling is already actively running
        if (currentSessionId != null && heartbeatJob?.isActive == true) {
            return
        }

        val sessionId = getOrCreateSessionId()
        startHeartbeatLoop(sessionId)
    }

    /**
     * Called when audio playback pauses, stops, or completes.
     */
    fun onPlaybackStopped() {
        isAudioPlaying = false

        if (!isPresenceEnabled(context)) {
            _liveStatus.value = LivePresenceStatus.DISABLED
            return
        }

        _liveStatus.value = LivePresenceStatus.IDLE

        // Immediately cease recurring heartbeats while playback is paused/stopped
        heartbeatJob?.cancel()
        heartbeatJob = null

        val sessionId = currentSessionId ?: return

        // Debounce stop to avoid terminating session during rapid track transitions or brief buffering
        stopJob?.cancel()
        stopJob = scope.launch {
            delay(STOP_DEBOUNCE_MS)
            if (!isAudioPlaying && isActive) {
                sendStop(sessionId, installationId)
                if (currentSessionId == sessionId) {
                    clearSessionId()
                }
            }
        }
    }

    /**
     * Responds to user enabling/disabling presence in Settings.
     */
    fun onPresenceSettingChanged(enabled: Boolean) {
        if (!enabled) {
            _liveStatus.value = LivePresenceStatus.DISABLED
            val sessionId = currentSessionId
            heartbeatJob?.cancel()
            heartbeatJob = null
            stopJob?.cancel()
            stopJob = null
            clearSessionId()
            if (sessionId != null) {
                scope.launch {
                    sendStop(sessionId, installationId)
                }
            }
        } else {
            _liveStatus.value = if (isAudioPlaying) LivePresenceStatus.ACTIVE else LivePresenceStatus.IDLE
            if (isAudioPlaying) {
                onPlaybackStarted()
            }
        }
    }

    /**
     * Called when the service is destroyed. Ensures any active session is immediately ended.
     */
    fun release() {
        synchronized(Companion) {
            if (activeInstance === this) {
                activeInstance = null
            }
        }

        _liveStatus.value = if (isPresenceEnabled(context)) LivePresenceStatus.IDLE else LivePresenceStatus.DISABLED

        heartbeatJob?.cancel()
        heartbeatJob = null
        stopJob?.cancel()
        stopJob = null

        val sessionId = currentSessionId
        clearSessionId()

        if (sessionId != null) {
            scope.launch {
                sendStop(sessionId, installationId)
            }
        }
    }

    internal fun cleanupInternal(sendStopCall: Boolean) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        stopJob?.cancel()
        stopJob = null
        val sessionId = currentSessionId
        if (sendStopCall && sessionId != null) {
            clearSessionId()
            scope.launch {
                sendStop(sessionId, installationId)
            }
        }
    }

    private fun startHeartbeatLoop(sessionId: String) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - lastHeartbeatTimestampMs

            // Send initial heartbeat immediately if this is a new session or the previous heartbeat is stale (>= 120s)
            if (lastHeartbeatTimestampMs == 0L || elapsed >= HEARTBEAT_INTERVAL_MS) {
                sendHeartbeatWithRetry(sessionId, installationId)
            } else {
                // If resuming within 120s (e.g. track change, seek, brief pause), wait the remaining window
                val remainingDelay = (HEARTBEAT_INTERVAL_MS - elapsed).coerceAtLeast(1000L)
                delay(remainingDelay)
                if (isActive && isAudioPlaying && currentSessionId == sessionId) {
                    sendHeartbeatWithRetry(sessionId, installationId)
                }
            }

            while (isActive && isAudioPlaying && currentSessionId == sessionId) {
                delay(HEARTBEAT_INTERVAL_MS)
                if (!isActive || !isAudioPlaying || currentSessionId != sessionId) break
                sendHeartbeatWithRetry(sessionId, installationId)
            }
        }
    }

    private suspend fun sendHeartbeatWithRetry(sessionId: String, installId: String) {
        if (!isValidUUID(sessionId) || !isValidUUID(installId)) {
            Log.w(TAG, "Heartbeat aborted: invalid UUID format")
            return
        }

        // Never start a new heartbeat request when another heartbeat request is in flight
        if (!isHeartbeatInFlight.compareAndSet(false, true)) {
            Log.d(TAG, "Heartbeat already in flight, skipping duplicate call")
            return
        }

        try {
            var attempt = 0
            val maxAttempts = 3
            var backoffMs = 5_000L

            while (attempt < maxAttempts && currentCoroutineContext().isActive && isAudioPlaying && currentSessionId == sessionId) {
                attempt++
                val result = executeHeartbeatCall(sessionId, installId)
                if (result.isSuccess) {
                    lastHeartbeatTimestampMs = SystemClock.elapsedRealtime()
                    return
                }

                val isRecoverable = result.exceptionOrNull()?.let { isRecoverableError(it) } ?: false
                if (!isRecoverable || attempt >= maxAttempts) {
                    Log.d(TAG, "Heartbeat attempt $attempt failed (recoverable=$isRecoverable), will retry on next 120s window")
                    break
                }

                delay(backoffMs)
                backoffMs *= 2 // 5s -> 10s
            }
        } finally {
            isHeartbeatInFlight.set(false)
        }
    }

    private fun executeHeartbeatCall(sessionId: String, installId: String): Result<Unit> {
        if (!isConfigured()) {
            return Result.failure(IllegalStateException("Live API URL not configured"))
        }
        return try {
            val json = "{\"sessionId\":\"$sessionId\",\"installationId\":\"$installId\"}"
            val body = json.toRequestBody(JSON_MEDIA_TYPE)
            val request = buildSecureRequest("$BASE_URL/v1/presence/heartbeat")
                .post(body)
                .build()

            secureHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    val code = response.code
                    Result.failure(HttpException(code, "HTTP $code"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sendStop(sessionId: String, installId: String) {
        if (!isConfigured()) return
        if (!isValidUUID(sessionId) || !isValidUUID(installId)) {
            Log.w(TAG, "Stop aborted: invalid UUID format")
            return
        }

        // Send stop request at most once per session
        if (sessionId == lastStoppedSessionId) {
            Log.d(TAG, "Stop already sent for session $sessionId")
            return
        }

        if (!isStopInFlight.compareAndSet(false, true)) {
            Log.d(TAG, "Stop call already in flight")
            return
        }

        try {
            lastStoppedSessionId = sessionId
            val json = "{\"sessionId\":\"$sessionId\",\"installationId\":\"$installId\"}"
            val body = json.toRequestBody(JSON_MEDIA_TYPE)
            val request = buildSecureRequest("$BASE_URL/v1/presence/stop")
                .post(body)
                .build()

            secureHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.d(TAG, "Stop response code: ${response.code}")
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Stop network call ignored: ${e.message}")
        } finally {
            isStopInFlight.set(false)
        }
    }

    private fun isRecoverableError(throwable: Throwable): Boolean {
        return when (throwable) {
            is IOException -> true
            is HttpException -> throwable.code >= 500
            else -> false
        }
    }

    private class HttpException(val code: Int, message: String) : Exception(message)

    private fun getOrCreateInstallationId(): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var id = prefs.getString(KEY_INSTALLATION_ID, null)
        if (id == null || !isValidUUID(id)) {
            id = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_INSTALLATION_ID, id).apply()
        }
        return id
    }

    private fun getSavedSessionId(): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SESSION_ID, null)
    }

    private fun getOrCreateSessionId(): String {
        var id = currentSessionId
        if (id == null || !isValidUUID(id)) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            id = prefs.getString(KEY_SESSION_ID, null)
            if (id == null || !isValidUUID(id)) {
                id = UUID.randomUUID().toString()
            }
            currentSessionId = id
            prefs.edit().putString(KEY_SESSION_ID, id).apply()
        }
        return id
    }

    private fun clearSessionId() {
        currentSessionId = null
        lastHeartbeatTimestampMs = 0L
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_SESSION_ID).apply()
    }
}
