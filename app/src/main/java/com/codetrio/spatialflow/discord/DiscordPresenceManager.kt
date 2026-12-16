package com.codetrio.spatialflow.discord

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.model.SongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object DiscordPresenceManager {
    private const val TAG = "DiscordPresenceManager"
    private const val HOLD_TIMEOUT_MS = 6_000L

    private val started = AtomicBoolean(false)
    private val updateGeneration = AtomicLong(0L)
    private val rpcMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var rpcInstance: DiscordRPC? = null
    private var rpcToken: String? = null

    private var activeHoldState: ActiveHoldState? = null
    private var lastAppliedVisible: LastAppliedVisiblePresence? = null

    private val isRunningState = MutableStateFlow(false)
    val isRunningFlow = isRunningState.asStateFlow()

    fun isRunning(): Boolean = isRunningState.value

    fun start(context: Context) {
        if (!started.getAndSet(true)) {
            Log.d(TAG, "DiscordPresenceManager started")
        }
    }

    fun stop(clearActivity: Boolean = true) {
        scope.launch {
            rpcMutex.withLock {
                if (clearActivity) {
                    runCatching { rpcInstance?.stopActivity() }
                }
                runCatching { rpcInstance?.closeRPC() }
                rpcInstance = null
                rpcToken = null
                activeHoldState = null
                lastAppliedVisible = null
                isRunningState.value = false
                Log.d(TAG, "DiscordPresenceManager stopped")
            }
        }
    }

    suspend fun clearNow(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        rpcMutex.withLock {
            try {
                rpcInstance?.stopActivity()
                activeHoldState = null
                lastAppliedVisible = null
                isRunningState.value = false
                true
            } catch (e: Exception) {
                Log.e(TAG, "clearNow failed", e)
                false
            }
        }
    }

    suspend fun updateNow(
        context: Context,
        song: SongItem?,
        positionMs: Long,
        isPaused: Boolean,
        isPlaying: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("discord_prefs", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("discord_rpc_enabled", true)
        val showWhenPaused = !prefs.getBoolean("discord_stop_on_pause", false)

        val token = DiscordOAuthRepository.getValidAccessToken(appContext)
        val hasToken = !token.isNullOrBlank()

        val input = DiscordPresenceInputs(
            enabled = enabled,
            hasToken = hasToken,
            song = song,
            isPlaying = isPlaying,
            showWhenPaused = showWhenPaused,
        )

        val holdContext = DiscordHoldContext(
            nowMs = System.currentTimeMillis(),
            activeHoldState = activeHoldState,
            lastAppliedVisiblePresence = lastAppliedVisible,
            holdTimeoutMs = HOLD_TIMEOUT_MS,
        )

        val resolution = deriveFinalDiscordPresenceDecision(input, holdContext)
        activeHoldState = resolution.nextHoldState

        val generation = updateGeneration.incrementAndGet()

        rpcMutex.withLock {
            if (generation != updateGeneration.get()) {
                return@withLock true
            }

            when (val decision = resolution.decision) {
                is DiscordPresenceDecision.Visible -> {
                    if (token.isNullOrBlank() || song == null) return@withLock false
                    val rpc = getOrCreateRpc(appContext, token)
                    val result = rpc.updateSong(
                        song = song,
                        currentPlaybackTimeMillis = positionMs,
                        isPaused = decision.isPaused,
                    )
                    if (result.isSuccess) {
                        lastAppliedVisible = LastAppliedVisiblePresence(
                            songId = decision.songId,
                            mode = decision.mode,
                            appliedAtMs = System.currentTimeMillis(),
                        )
                        isRunningState.value = true
                        true
                    } else {
                        isRunningState.value = false
                        false
                    }
                }

                is DiscordPresenceDecision.Hold -> {
                    // Retain current visible state during temporary buffering
                    true
                }

                is DiscordPresenceDecision.Hidden -> {
                    if (isRunningState.value) {
                        rpcInstance?.stopActivity()
                        isRunningState.value = false
                    }
                    true
                }
            }
        }
    }

    private suspend fun getOrCreateRpc(context: Context, token: String): DiscordRPC {
        val activeToken = DiscordOAuthRepository.getValidAccessToken(context) ?: token
        if (rpcInstance == null || rpcToken != activeToken) {
            runCatching { rpcInstance?.stopActivity() }
            runCatching { rpcInstance?.closeRPC() }
            rpcInstance = DiscordRPC(context.applicationContext, activeToken)
            rpcToken = activeToken
        }
        return rpcInstance ?: error("Discord RPC instance could not be created")
    }
}
