package com.codetrio.spatialflow.data.innertube

import android.content.Context
import android.util.Log
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.response.PlayerResponse
import io.ktor.client.call.body
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/**
 * Reports playback start and watchtime heartbeats through InnerTubeX's session-bound
 * [InnerTube.registerPlaybackWithSession] and [InnerTube.registerWatchtimeWithSession],
 * ensuring brand-account `X-Goog-PageId` and cookies are attached safely.
 */
class YouTubeTelemetryManager(
    private val context: Context,
) {
    private val TAG = "YouTubeTelemetry"
    private val appPrefs by lazy { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    private val coroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var fetchJob: Job? = null

    @Volatile private var currentVideoId: String? = null
    @Volatile private var currentDurationMs: Long = 0
    @Volatile private var currentPositionMs: Long = 0
    @Volatile private var lastReportedTimeMs: Long = 0
    @Volatile private var isPlaying: Boolean = false

    @Volatile private var activePlaybackUrl: String? = null
    @Volatile private var activeWatchtimeUrl: String? = null
    @Volatile private var activeSession: InnerTube.SessionSnapshot? = null

    @Volatile private var cpn: String = ""
    @Volatile private var sessionStartTimeMs: Long = 0

    fun onSongChanged(videoId: String, durationMs: Long) {
        if (currentVideoId == videoId) return
        stopTelemetry()

        currentVideoId = videoId
        currentDurationMs = durationMs
        lastReportedTimeMs = 0
        cpn = generateClientPlaybackNonce()
        sessionStartTimeMs = System.currentTimeMillis()

        if (appPrefs.getBoolean("pause_history", false)) {
            Log.d(TAG, "History tracking is paused. Skipping YouTube Telemetry for $videoId.")
            return
        }

        val snapshot = InnerTubeBase.innerTube.sessionSnapshot()
        if (snapshot.cookie.isNullOrBlank()) {
            Log.w(TAG, "No authenticated user session found, skipping telemetry URL fetch.")
            return
        }
        activeSession = snapshot

        val cachedUrls = YouTubeMusic.getCachedTrackingUrls(videoId)
        if (cachedUrls != null) {
            activePlaybackUrl = cachedUrls.first
            activeWatchtimeUrl = cachedUrls.second
            val startUrl = activePlaybackUrl
                ?: "https://music.youtube.com/api/stats/playback?ns=yt&el=detailpage&docid=$videoId&ver=2"
            reportPlaybackStart(startUrl, snapshot)
            sendWatchtimePing(0, 0, capturedVideoId = videoId, capturedDurationMs = durationMs, capturedSession = snapshot)
        } else {
            fetchJob = coroutineScope.launch(Dispatchers.IO) {
                var pbUrl: String? = null
                var wtUrl: String? = null
                try {
                    val response = InnerTubeBase.innerTube.player(YouTubeClient.WEB_REMIX, videoId)
                    val player = response.body<PlayerResponse>()
                    pbUrl = player.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                    wtUrl = player.playbackTracking?.videostatsWatchtimeUrl?.baseUrl
                    YouTubeMusic.cacheTrackingUrls(videoId, pbUrl, wtUrl)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "Failed to fetch playbackTracking for $videoId: ${e.message}", e)
                }
                if (currentVideoId != videoId) return@launch
                activePlaybackUrl = pbUrl
                activeWatchtimeUrl = wtUrl
                val startUrl = pbUrl
                    ?: "https://music.youtube.com/api/stats/playback?ns=yt&el=detailpage&docid=$videoId&ver=2"
                reportPlaybackStart(startUrl, snapshot)
                sendWatchtimePing(
                    0,
                    0,
                    capturedVideoId = videoId,
                    capturedDurationMs = durationMs,
                    capturedWatchtimeUrl = wtUrl,
                    capturedSession = snapshot,
                )
            }
        }
    }

    fun onPlaybackStateChanged(playing: Boolean) {
        isPlaying = playing
    }

    fun updateProgress(positionMs: Long, durationMs: Long = 0) {
        if (kotlin.math.abs(positionMs - currentPositionMs) > 2000L) {
            val prevPos = lastReportedTimeMs / 1000
            val preSeekPos = currentPositionMs / 1000
            if (preSeekPos > prevPos) {
                sendWatchtimePing(prevPos, preSeekPos)
            }
            lastReportedTimeMs = positionMs
        }

        currentPositionMs = positionMs
        if (durationMs > 0 && currentDurationMs <= 0) {
            currentDurationMs = durationMs
        }

        if (!isPlaying || currentVideoId == null || currentDurationMs <= 0) return

        val positionSec = positionMs / 1000
        val lastReportedSec = lastReportedTimeMs / 1000

        if (lastReportedSec == 0L && positionSec >= 1L) {
            sendWatchtimePing(0, positionSec)
            lastReportedTimeMs = positionMs
            return
        }

        if (positionSec - lastReportedSec >= 30L) {
            sendWatchtimePing(lastReportedSec, positionSec)
            lastReportedTimeMs = positionMs
            return
        }

        val completionRatio = positionMs.toFloat() / currentDurationMs.toFloat()
        if (completionRatio >= 0.96f && (lastReportedTimeMs.toFloat() / currentDurationMs) < 0.96f) {
            sendWatchtimePing(lastReportedSec, positionSec)
            lastReportedTimeMs = positionMs
        }
    }

    private fun reportPlaybackStart(playbackUrl: String, snapshot: InnerTube.SessionSnapshot) {
        val currentCpn = cpn
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val forcedDomainUrl = playbackUrl.replace("https://s.youtube.com", "https://music.youtube.com")
                val response = InnerTubeBase.innerTube.registerPlaybackWithSession(
                    client = YouTubeClient.WEB_REMIX,
                    url = forcedDomainUrl,
                    cpn = currentCpn,
                    playlistId = null,
                    requestSession = snapshot,
                )
                Log.d(TAG, "Playback start telemetry ping sent (status: ${response.status.value})")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Failed to send playback start telemetry ping: ${e.message}")
            }
        }
    }

    private fun sendWatchtimePing(
        st: Long,
        et: Long,
        isFinalPing: Boolean = false,
        capturedCpn: String? = null,
        capturedSessionStartTimeMs: Long? = null,
        capturedWatchtimeUrl: String? = null,
        capturedVideoId: String? = null,
        capturedDurationMs: Long? = null,
        capturedSession: InnerTube.SessionSnapshot? = null,
    ) {
        if (appPrefs.getBoolean("pause_history", false)) return

        val videoId = capturedVideoId ?: currentVideoId ?: return
        val snapshot = capturedSession ?: activeSession ?: InnerTubeBase.innerTube.sessionSnapshot()
        if (snapshot.cookie.isNullOrBlank()) return

        val currentCpn = capturedCpn ?: cpn
        val currentSessionStartTimeMs = capturedSessionStartTimeMs ?: sessionStartTimeMs
        val baseWatchtimeUrl = capturedWatchtimeUrl ?: activeWatchtimeUrl
        val forcedDomainUrl = baseWatchtimeUrl?.replace("https://s.youtube.com", "https://music.youtube.com")
        val baseUrl = forcedDomainUrl
            ?: "https://music.youtube.com/api/stats/watchtime?ns=yt&el=detailpage&docid=$videoId&ver=2"

        val rtSec = ((System.currentTimeMillis() - currentSessionStartTimeMs) / 1000).coerceAtLeast(0L)
        val lengthSec = (capturedDurationMs ?: currentDurationMs) / 1000
        val reachedEnd = lengthSec > 0 && et >= lengthSec * 0.95

        coroutineScope.launch(Dispatchers.IO) {
            try {
                val response = InnerTubeBase.innerTube.registerWatchtimeWithSession(
                    client = YouTubeClient.WEB_REMIX,
                    url = baseUrl,
                    cpn = currentCpn,
                    startTimes = st.toString(),
                    endTimes = et.toString(),
                    currentMediaTime = et.toString(),
                    realTime = rtSec.toString(),
                    final = isFinalPing || reachedEnd,
                    format = 251,
                    requestSession = snapshot,
                )
                Log.d(TAG, "Watchtime telemetry ping sent [st=$st, et=$et] (status: ${response.status.value})")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Failed to send watchtime telemetry ping: ${e.message}")
            }
        }
    }

    fun stopTelemetry() {
        val jobToCancel = fetchJob
        fetchJob = null

        val prevVideoId = currentVideoId
        val prevPos = lastReportedTimeMs / 1000
        val finalPos = currentPositionMs / 1000
        val prevDur = currentDurationMs / 1000

        val capturedCpn = cpn
        val capturedSessionStartTimeMs = sessionStartTimeMs
        val capturedWatchtimeUrl = activeWatchtimeUrl
        val capturedDurationMs = currentDurationMs
        val capturedSession = activeSession

        currentVideoId = null
        currentDurationMs = 0
        currentPositionMs = 0
        lastReportedTimeMs = 0
        activePlaybackUrl = null
        activeWatchtimeUrl = null
        activeSession = null

        coroutineScope.launch {
            try {
                jobToCancel?.cancelAndJoin()
            } catch (_: CancellationException) {
            }

            if (prevVideoId != null && prevDur > 0 && finalPos >= prevPos) {
                sendWatchtimePing(
                    st = prevPos,
                    et = finalPos,
                    isFinalPing = true,
                    capturedCpn = capturedCpn,
                    capturedSessionStartTimeMs = capturedSessionStartTimeMs,
                    capturedWatchtimeUrl = capturedWatchtimeUrl,
                    capturedVideoId = prevVideoId,
                    capturedDurationMs = capturedDurationMs,
                    capturedSession = capturedSession,
                )
            }
        }
    }

    fun destroy() {
        try {
            coroutineScope.cancel()
        } catch (_: CancellationException) {
        }
        fetchJob?.cancel()
    }
}
