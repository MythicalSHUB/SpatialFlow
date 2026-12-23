package com.codetrio.spatialflow.ui.player.share.theme

import com.codetrio.spatialflow.ui.player.canvas.CanvasArtwork
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class ShareBackdropSource {
    YOUTUBE_VIDEO,
    CANVAS,
    FLUID,
}

/**
 * Policy validating whether a YouTube video background can stay aligned with the song's audio
 * and selected lyric clip window before showing/exporting it, plus shared Canvas/Video priority
 * helpers used identically by preview and export.
 *
 * Uses `clipStartMs + syncOffsetMs` and `clipEndMs + syncOffsetMs` so long music-video intros
 * can be shifted cleanly within [MIN_SYNC_OFFSET_MS]..[MAX_SYNC_OFFSET_MS] (±60s).
 */
object ShareVideoBackgroundPolicy {
    const val MIN_SYNC_OFFSET_MS = -60_000L
    const val MAX_SYNC_OFFSET_MS = 60_000L
    const val DURATION_MATCH_TOLERANCE_MS = 3_000L

    /**
     * Extracts preferred (primary, fallback) looping Canvas video URLs using the same priority
     * chain as `AppleMusicBackground`.
     */
    fun resolveCanvasUrls(canvasArtwork: CanvasArtwork?): Pair<String?, String?> {
        val primary = canvasArtwork?.preferredVerticalAnimationUrl
            ?: canvasArtwork?.preferredAnimationUrl
            ?: canvasArtwork?.videoUrlVertical
            ?: canvasArtwork?.videoUrl
            ?: canvasArtwork?.animated
        val fallback = canvasArtwork?.videoUrl?.takeIf { it != primary }
            ?: canvasArtwork?.animated?.takeIf { it != primary }
        return primary?.takeIf { it.isNotBlank() } to fallback?.takeIf { it.isNotBlank() }
    }

    fun isHlsCanvasUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.contains(".m3u8") || lower.contains("format=m3u8") || lower.contains("/hls/")
    }

    /**
     * Single priority rule shared by Share preview and MP4 export:
     * 1. Active YouTube video player mode (`isVideoModeActive`) -> try YouTube video first.
     * 2. Playable Canvas artwork -> Canvas (matching pre-upgrade behavior).
     * 3. Real YouTube music video (`OMV` / `UGC` / `isVideo`, NOT static `ATV`) -> YouTube video.
     * 4. Otherwise -> Fluid + blurred cover.
     */
    fun resolveShareBackdropSource(
        isFluidTheme: Boolean,
        isVideoModeActive: Boolean,
        hasCanvas: Boolean,
        isRealMusicVideo: Boolean,
        hasVideoId: Boolean,
    ): ShareBackdropSource {
        if (!isFluidTheme) return ShareBackdropSource.FLUID
        return when {
            isVideoModeActive && hasVideoId -> ShareBackdropSource.YOUTUBE_VIDEO
            hasCanvas -> ShareBackdropSource.CANVAS
            isRealMusicVideo && hasVideoId -> ShareBackdropSource.YOUTUBE_VIDEO
            else -> ShareBackdropSource.FLUID
        }
    }

    enum class VideoRejectReason {
        UNAVAILABLE,
        TOO_SHORT_FOR_CLIP,
        START_BEFORE_ZERO,
        LENGTH_MISMATCH,
        DECODE_FAILED,
    }

    sealed interface Decision {
        data class Accepted(val syncOffsetMs: Long) : Decision
        data class Rejected(
            val reason: VideoRejectReason,
            val message: String,
            val deltaMs: Long = 0L,
            val canForceWithOffset: Boolean = false,
        ) : Decision
    }

    fun clampOffset(offsetMs: Long): Long =
        offsetMs.coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)

    fun evaluate(
        clipStartMs: Long,
        clipEndMs: Long,
        songDurationMs: Long,
        videoDurationMs: Long,
        syncOffsetMs: Long = 0L,
        userForcedOffset: Boolean = false,
    ): Decision {
        if (videoDurationMs <= 0L) {
            return Decision.Rejected(
                reason = VideoRejectReason.UNAVAILABLE,
                message = "Video duration unavailable — using Fluid",
            )
        }

        val clampedOffset = clampOffset(syncOffsetMs)
        val shiftedStart = clipStartMs + clampedOffset
        val shiftedEnd = clipEndMs + clampedOffset

        if (shiftedStart < 0L) {
            return Decision.Rejected(
                reason = VideoRejectReason.START_BEFORE_ZERO,
                message = "Offset moves clip before video start — adjust offset",
                deltaMs = shiftedStart,
                canForceWithOffset = true,
            )
        }

        if (shiftedEnd > videoDurationMs) {
            val shortByMs = shiftedEnd - videoDurationMs
            val shortSec = (shortByMs / 100.0).roundToLong() / 10.0
            return Decision.Rejected(
                reason = VideoRejectReason.TOO_SHORT_FOR_CLIP,
                message = "Video ends ${shortSec}s before this clip — using Fluid",
                deltaMs = -shortByMs,
                canForceWithOffset = true,
            )
        }

        if (songDurationMs > 0L && !userForcedOffset) {
            val diff = videoDurationMs - songDurationMs
            if (abs(diff) > DURATION_MATCH_TOLERANCE_MS) {
                val sec = (abs(diff) / 100.0).roundToLong() / 10.0
                val relation = if (diff > 0L) "longer" else "shorter"
                return Decision.Rejected(
                    reason = VideoRejectReason.LENGTH_MISMATCH,
                    message = "Video is ${sec}s $relation than audio — using Fluid",
                    deltaMs = diff,
                    canForceWithOffset = true,
                )
            }
        }

        return Decision.Accepted(syncOffsetMs = clampedOffset)
    }
}
