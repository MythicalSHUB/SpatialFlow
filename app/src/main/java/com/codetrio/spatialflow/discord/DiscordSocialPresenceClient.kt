package com.codetrio.spatialflow.discord

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object DiscordSocialPresenceClient {
    private const val TAG = "DiscordSocialPresenceClient"
    private const val MAX_SEND_ATTEMPTS = 2

    private val mutex = Mutex()
    private val callbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var gateway: GatewayClient? = null
    @Volatile private var activeToken: String? = null
    @Volatile private var transportInvalidatedListener: ((String) -> Unit)? = null

    val isStarted: Boolean
        get() = isConnectionUsable()

    private fun isConnectionUsable(): Boolean {
        val currentGateway = gateway
        val currentToken = activeToken
        return currentGateway != null &&
            !currentToken.isNullOrBlank() &&
            currentGateway.isReady()
    }

    fun setOnTransportInvalidated(listener: ((String) -> Unit)?) {
        transportInvalidatedListener = listener
    }

    suspend fun updatePresence(
        accessToken: String,
        activity: DiscordPresenceActivity,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val token = accessToken.trim()
            if (token.isBlank()) {
                return@withLock Result.failure(IllegalArgumentException("Discord access token is missing"))
            }

            val presenceJson = buildPresencePayload(token, activity)
            var lastError: Throwable? = null

            repeat(MAX_SEND_ATTEMPTS) { attempt ->
                val connectResult = ensureConnected(token, force = attempt > 0)
                if (connectResult.isFailure) return@withLock connectResult

                val currentGateway = gateway
                val sent = if (currentGateway != null && currentGateway.isReady()) {
                    currentGateway.sendPresenceUpdate(presenceJson)
                } else {
                    false
                }

                if (sent) {
                    if (attempt > 0) {
                        Log.i(TAG, "updatePresence: sent after reconnect attempt=$attempt")
                    }
                    return@withLock Result.success(Unit)
                }

                lastError = Exception("Failed to send presence update (attempt=$attempt)")
                Log.w(TAG, "updatePresence: send failed, reconnecting attempt=$attempt")
                tearDownLocked("presence_send_failed_$attempt")
            }

            Result.failure(lastError ?: Exception("Failed to send presence update"))
        }
    }

    suspend fun clearPresence(accessToken: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val token = accessToken?.trim().orEmpty()
            val empty = JSONObject().apply {
                put("activities", JSONArray())
                put("afk", false)
                put("since", JSONObject.NULL)
                put("status", "online")
            }

            var lastError: Throwable? = null
            repeat(MAX_SEND_ATTEMPTS) { attempt ->
                val currentGateway = gateway
                if (currentGateway == null || !currentGateway.isReady()) {
                    if (token.isBlank()) {
                        return@withLock Result.failure(Exception("Not connected"))
                    }
                    val connectResult = ensureConnected(token, force = currentGateway != null || attempt > 0)
                    if (connectResult.isFailure) return@withLock connectResult
                }

                val activeGateway = gateway
                val sent = if (activeGateway != null && activeGateway.isReady()) {
                    activeGateway.sendPresenceUpdate(empty)
                } else {
                    false
                }

                if (sent) return@withLock Result.success(Unit)

                lastError = Exception("Failed to clear presence (attempt=$attempt)")
                Log.w(TAG, "clearPresence: send failed, reconnecting attempt=$attempt")
                tearDownLocked("clear_send_failed_$attempt")
                if (token.isBlank()) return@withLock Result.failure(lastError)
            }

            Result.failure(lastError ?: Exception("Failed to clear presence"))
        }
    }

    suspend fun close(): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            tearDownLocked("close")
            DiscordAssetRegistrar.clearCache()
            Result.success(Unit)
        }
    }

    private suspend fun ensureConnected(
        token: String,
        force: Boolean = false,
    ): Result<Unit> {
        val currentGateway = gateway
        val currentToken = activeToken
        if (!force && currentToken == token && currentGateway != null && currentGateway.isReady()) {
            return Result.success(Unit)
        }

        if (currentGateway != null) {
            Log.d(TAG, "ensureConnected: reconnecting force=$force tokenMatch=${currentToken == token} ready=${currentGateway.isReady()}")
        }

        tearDownLocked(if (force) "ensure_force" else "ensure_reconnect")

        val newGateway = GatewayClient()
        attachCallbacks(newGateway)

        return try {
            newGateway.connect(token)
            if (!newGateway.isReady()) {
                throw IllegalStateException("Gateway connected but not ready (isConnected=${newGateway.isConnected()}, isReady=${newGateway.isReady()})")
            }

            gateway = newGateway
            activeToken = token
            Log.i(TAG, "ensureConnected: connected")
            Result.success(Unit)
        } catch (e: CancellationException) {
            cleanNewGateway(newGateway)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "ensureConnected failed", e)
            cleanNewGateway(newGateway)
            Result.failure(e)
        }
    }

    private fun attachCallbacks(newGateway: GatewayClient) {
        newGateway.onClose = { info ->
            Log.w(TAG, "gateway closed code=${info.code} reason=${info.reason} resumable=${info.resumable}")
            invalidateGatewayAsync(newGateway, "gateway_closed_${info.code}")
        }
        newGateway.onError = { error ->
            Log.w(TAG, "gateway error: ${error.message}", error)
        }
        newGateway.onReady = {
            Log.d(TAG, "gateway ready")
        }
    }

    private fun invalidateGatewayAsync(expectedGateway: GatewayClient, reason: String) {
        callbackScope.launch {
            var invalidated = false
            mutex.withLock {
                if (gateway === expectedGateway) {
                    tearDownLocked(reason)
                    invalidated = true
                }
            }
            if (invalidated) {
                notifyTransportInvalidated(reason)
            }
        }
    }

    private fun notifyTransportInvalidated(reason: String) {
        runCatching { transportInvalidatedListener?.invoke(reason) }
            .onFailure { error ->
                Log.w(TAG, "transport invalidation listener failed", error)
            }
    }

    private fun cleanNewGateway(newGateway: GatewayClient) {
        newGateway.onClose = null
        newGateway.onError = null
        newGateway.onReady = null
        newGateway.onDebug = null
        runCatching { newGateway.disconnect() }
    }

    private fun tearDownLocked(reason: String) {
        val currentGateway = gateway
        if (currentGateway != null) {
            Log.d(TAG, "tearDownLocked: $reason")
            currentGateway.onClose = null
            currentGateway.onError = null
            currentGateway.onReady = null
            currentGateway.onDebug = null
            runCatching { currentGateway.disconnect() }
        }
        gateway = null
        activeToken = null
    }

    private suspend fun buildPresencePayload(
        token: String,
        activity: DiscordPresenceActivity,
    ): JSONObject {
        val (resolvedLarge, resolvedSmall) = DiscordAssetRegistrar.resolveImages(
            accessToken = token,
            largeImage = activity.assets.largeImage,
            smallImage = activity.assets.smallImage,
        )

        val activityJson = JSONObject()
        activityJson.put("name", activity.name ?: "SpatialFlow")
        activityJson.put("type", activity.type.nativeValue)

        activity.details?.let { activityJson.put("details", it) }
        activity.state?.let { activityJson.put("state", it) }
        activityJson.put("application_id", activity.applicationId)

        val timestamps = JSONObject()
        activity.timestamps.startEpochSeconds?.let {
            timestamps.put("start", it * 1000L)
        }
        activity.timestamps.endEpochSeconds?.let {
            timestamps.put("end", it * 1000L)
        }
        if (timestamps.length() > 0) {
            activityJson.put("timestamps", timestamps)
        }

        val assets = JSONObject()
        resolvedLarge?.let { assets.put("large_image", it) }
        activity.assets.largeText?.let { assets.put("large_text", it) }
        resolvedSmall?.let { assets.put("small_image", it) }
        activity.assets.smallText?.let { assets.put("small_text", it) }
        if (assets.length() > 0) {
            activityJson.put("assets", assets)
        }

        if (activity.buttons.isNotEmpty()) {
            val buttonsArray = JSONArray()
            val metadataUrls = JSONArray()
            for (button in activity.buttons.take(2)) {
                buttonsArray.put(button.label)
                metadataUrls.put(button.url)
            }
            activityJson.put("buttons", buttonsArray)
            val metadata = JSONObject()
            metadata.put("button_urls", metadataUrls)
            activityJson.put("metadata", metadata)
        }

        activityJson.put(
            "platform",
            DiscordActivityPlatform.wireValueFromBit(activity.supportedPlatforms),
        )

        val activities = JSONArray()
        activities.put(activityJson)

        val payload = JSONObject()
        payload.put("activities", activities)
        payload.put("afk", false)
        payload.put("since", JSONObject.NULL)
        payload.put(
            "status",
            when (activity.onlineStatus) {
                DiscordOnlineStatus.Idle -> "idle"
                DiscordOnlineStatus.Dnd -> "dnd"
                DiscordOnlineStatus.Invisible -> "invisible"
                else -> "online"
            },
        )

        return payload
    }
}
