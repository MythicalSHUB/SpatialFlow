package com.codetrio.spatialflow.service.quality

import android.content.Context
import android.util.Log
import com.codetrio.spatialflow.data.sourcepool.LosslessProvider
import com.codetrio.spatialflow.data.sourcepool.LosslessStreamResolver
import com.codetrio.spatialflow.data.sourcepool.LosslessStreamResult
import com.codetrio.spatialflow.util.ConsoleLogger
import com.codetrio.spatialflow.util.QualityModeSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Realtime Quality Upgrade supervisor ported from BitChord 1.9.1.
 *
 * Automatically conducts the "second look" for tracks that started on fast
 * lossy fallbacks (e.g. YouTube Opus/AAC 160kbps) while the listener is already
 * hearing audio. Searches for genuine Lossless FLAC / Hi-Res copies across Muzo Data API,
 * Monochrome, Qobuz, Tidal, Deezer, and JioSaavn and prepares seamless hot-swapping into ExoPlayer.
 */
object QualityUpgradeManager {

    private const val TAG = "QualityUpgradeManager"
    const val DEFAULT_SLACK_SECONDS = 5
    const val MIN_REMAINING_DURATION_MS = 15_000L

    data class Pending(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationSec: Long?,
        val currentFormatTag: String?,
        val currentUrl: String?,
        val servedBy: String? = null
    )

    private val pending = ConcurrentHashMap<String, Pending>()
    private val asked = ConcurrentHashMap.newKeySet<String>()
    private val refused = ConcurrentHashMap.newKeySet<String>()
    private val shelved = ConcurrentHashMap<String, LosslessStreamResult>()
    private val handAsked = ConcurrentHashMap.newKeySet<String>()

    fun isPending(videoId: String?): Boolean = videoId != null && pending.containsKey(videoId)

    fun isUpgrading(videoId: String?): Boolean = videoId != null && (pending.containsKey(videoId) || videoId in handAsked)

    fun isLosslessFormat(formatTag: String?): Boolean {
        if (formatTag.isNullOrBlank()) return false
        val upper = formatTag.uppercase()
        return upper.contains("FLAC") || upper.contains("HI-RES") || upper.contains("LOSSLESS") || upper.contains("24-BIT")
    }

    /**
     * Records that [videoId] started playing on a lossy or fallback stream and is eligible
     * for a background second look.
     */
    fun settledForLess(
        videoId: String,
        title: String,
        artist: String,
        durationSec: Long?,
        currentFormatTag: String?,
        currentUrl: String?
    ): Boolean {
        if (videoId.isBlank() || title.isBlank()) return false
        if (isLosslessFormat(currentFormatTag)) return false
        if (videoId in refused && videoId !in handAsked) return false
        if (videoId in asked && videoId !in handAsked) return false

        pending[videoId] = Pending(
            videoId = videoId,
            title = title,
            artist = artist,
            durationSec = durationSec,
            currentFormatTag = currentFormatTag,
            currentUrl = currentUrl
        )
        Log.d(TAG, "'$title' ($videoId) started on fallback ($currentFormatTag); queued for realtime quality upgrade")
        ConsoleLogger.stream("⚡ '$title' queued for realtime lossless upgrade search")
        return true
    }

    /**
     * User explicitly requested an upgrade from the Player Options menu.
     */
    fun askByHand(
        videoId: String,
        title: String,
        artist: String,
        durationSec: Long?,
        currentFormatTag: String?,
        currentUrl: String?
    ) {
        handAsked += videoId
        asked -= videoId
        refused -= videoId
        pending[videoId] = Pending(
            videoId = videoId,
            title = title,
            artist = artist,
            durationSec = durationSec,
            currentFormatTag = currentFormatTag,
            currentUrl = currentUrl
        )
        Log.d(TAG, "Manual upgrade requested for '$title' ($videoId)")
    }

    /**
     * Searches for a lossless upgrade candidate stream.
     */
    suspend fun lookAgain(
        videoId: String,
        playingDurationSec: Long?,
        context: Context
    ): LosslessStreamResult? = withContext(Dispatchers.IO) {
        val waiting = pending[videoId] ?: return@withContext null
        val prefs = context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        val realtimeUpgradeEnabled = prefs.getBoolean("realtime_quality_upgrade", true)
        val isManual = videoId in handAsked

        if (!realtimeUpgradeEnabled && !isManual) {
            pending.remove(videoId)
            QualityUpgradeUiState.notifyUpgradeFailed("Realtime upgrade disabled in settings")
            return@withContext null
        }

        val slackSeconds = prefs.getInt("upgrade_length_slack_seconds", DEFAULT_SLACK_SECONDS)
        val effectiveDuration = playingDurationSec ?: waiting.durationSec

        val preferHiRes = QualityModeSelector.isBitPerfectActive(context)
        val pipeline = QualityModeSelector.getActiveLosslessPriorityPipeline(context)
        val providerNames = pipeline.joinToString(", ") { it.displayName }

        QualityUpgradeUiState.notifyUpgradeStarted(
            initialMessage = "Searching $providerNames (Try 1)"
        )

        Log.d(TAG, "Searching for lossless upgrade for '${waiting.title}' by ${waiting.artist} (dur: ${effectiveDuration}s, slack: ±${slackSeconds}s)...")
        ConsoleLogger.stream("🔍 Searching for lossless stream for '${waiting.title}' (±${slackSeconds}s tolerance)...")

        var foundResult: LosslessStreamResult? = null
        try {
            // Attempt 1: Fast direct search across prioritized pipeline with user's slack
            QualityUpgradeUiState.updateProgress(1, "Searching $providerNames (Try 1: ±${slackSeconds}s)")
            val result = LosslessStreamResolver.resolveStream(
                videoId = videoId,
                title = waiting.title,
                artist = waiting.artist,
                durationSeconds = effectiveDuration,
                preferHiRes = preferHiRes,
                pipeline = pipeline,
                context = context,
                skipCommunityPool = false
            )

            if (result != null && result.url.isNotBlank() && isLosslessFormat(result.formatTag)) {
                foundResult = result
            } else if (waiting.title.isNotBlank()) {
                // Attempt 2: If no immediate hit, try with sanitized title stripping noisy tags like (Official Audio)
                QualityUpgradeUiState.updateProgress(2, "Refining search across sources (Try 2: ±${slackSeconds + 3}s)")
                val cleanTitle = waiting.title.replace(Regex("""(?i)\s*[\(\[](official\s*)?(audio|video|music\s*video|lyric\s*video|hd|hq)[\)\]]"""), "").trim()
                val result2 = LosslessStreamResolver.resolveStream(
                    videoId = videoId,
                    title = cleanTitle,
                    artist = waiting.artist,
                    durationSeconds = effectiveDuration,
                    preferHiRes = preferHiRes,
                    pipeline = pipeline,
                    context = context,
                    skipCommunityPool = false
                )
                if (result2 != null && result2.url.isNotBlank() && isLosslessFormat(result2.formatTag)) {
                    foundResult = result2
                }
            }

            if (foundResult != null) {
                Log.d(TAG, "Found lossless upgrade stream for '$videoId' -> ${foundResult.formatTag} (${foundResult.providerName})")
                ConsoleLogger.stream("✨ Found lossless upgrade for '${waiting.title}': ${foundResult.formatTag} (${foundResult.providerName})")
            } else {
                QualityUpgradeUiState.notifyUpgradeFailed("Checked ${pipeline.size} sources (${QualityUpgradeUiState.attemptCount.value} tries). No lossless copy matched.")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error resolving upgrade stream for $videoId: ${e.message}")
            val detail = e.message?.takeIf { it.isNotBlank() && !it.contains("Exception") && it.length <= 64 }
                ?: "Could not reach lossless sources right now"
            QualityUpgradeUiState.notifyUpgradeFailed(detail)
        } finally {
            pending.remove(videoId)
            handAsked -= videoId
            asked += videoId
        }

        foundResult
    }

    fun refuseUpgrades(videoId: String) {
        refused += videoId
        pending.remove(videoId)
        shelved.remove(videoId)
        handAsked -= videoId
        Log.d(TAG, "Upgrades refused for $videoId after failure")
    }

    fun shelve(videoId: String, result: LosslessStreamResult) {
        shelved[videoId] = result
        asked -= videoId
        Log.d(TAG, "Upgrade shelved for $videoId against return visit")
    }

    fun shelvedFor(videoId: String): LosslessStreamResult? = shelved[videoId]

    fun unshelve(videoId: String) {
        shelved.remove(videoId)
    }

    fun forget(videoId: String) {
        pending.remove(videoId)
        shelved.remove(videoId)
        handAsked -= videoId
    }

    fun forgetLastSession() {
        pending.clear()
        shelved.clear()
        asked.clear()
        refused.clear()
        handAsked.clear()
        QualityUpgradeUiState.reset()
    }
}
