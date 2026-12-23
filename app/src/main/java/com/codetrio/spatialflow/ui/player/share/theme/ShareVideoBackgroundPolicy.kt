package com.codetrio.spatialflow.ui.player.share.theme

import com.codetrio.spatialflow.ui.player.canvas.CanvasArtwork
import java.util.Locale

enum class ShareBackdropSource {
    CANVAS,
    FLUID,
}

data class KawaseBlurParams(
    val enabled: Boolean,
    val useLevel3: Boolean,
    val useLevel4: Boolean,
    val offset1: Float,
    val offset2: Float,
    val offset3: Float,
    val extraBounce1Offset: Float,
    val extraBounce2Offset: Float,
    val extraBounce3Offset: Float,
)

/**
 * Shared Canvas / Fluid backdrop resolution, brightness/blur constants, and Dual-Kawase blur
 * pyramid schedule used identically by Share live preview and MP4 export.
 */
object ShareVideoBackgroundPolicy {
    const val MIN_VIDEO_BRIGHTNESS = 0.20f
    const val MAX_VIDEO_BRIGHTNESS = 1.0f
    const val DEFAULT_VIDEO_BRIGHTNESS = 0.64f
    const val DEFAULT_VIDEO_BLUR = 0f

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
     * Single backdrop priority rule shared by Share preview and MP4 export (YT & Own Video removed):
     * - Solid (`!isFluidTheme`) -> returns [ShareBackdropSource.FLUID] (card paints solid gradient).
     * - Explicit user selection ([forcedSource]) when available.
     * - Default: [ShareBackdropSource.CANVAS] when available, else [ShareBackdropSource.FLUID].
     */
    fun resolveShareBackdropSource(
        isFluidTheme: Boolean,
        hasCanvas: Boolean,
        forcedSource: ShareBackdropSource? = null,
    ): ShareBackdropSource {
        if (!isFluidTheme) return ShareBackdropSource.FLUID
        when (forcedSource) {
            ShareBackdropSource.FLUID -> return ShareBackdropSource.FLUID
            ShareBackdropSource.CANVAS -> if (hasCanvas) return ShareBackdropSource.CANVAS
            null -> Unit
        }
        return if (hasCanvas) ShareBackdropSource.CANVAS else ShareBackdropSource.FLUID
    }

    /**
     * Maps normalized blur strength (`0f..1f`) to a 4-level Dual-Kawase pyramid (`1/2..1/16`) with
     * up to 3 extra `L3 <-> L4` energy-preserving bounces for ultra-deep creamy frosted glass at
     * high strengths. Every offset stays capped at `<= 2.0f` so adjacent bilinear taps overlap cleanly
     * (zero box/comb artifacts at any slider value).
     */
    fun kawaseBlurParamsForStrength(blurStrength: Float): KawaseBlurParams {
        val s = blurStrength.coerceIn(0f, 1f)
        if (s <= 0.01f) {
            return KawaseBlurParams(
                enabled = false,
                useLevel3 = false,
                useLevel4 = false,
                offset1 = 0f,
                offset2 = 0f,
                offset3 = 0f,
                extraBounce1Offset = 0f,
                extraBounce2Offset = 0f,
                extraBounce3Offset = 0f,
            )
        }
        val offset1 = 0.25f + s * 1.75f
        val useLevel3 = s > 0.10f
        val offset2 = if (useLevel3) (((s - 0.10f) / 0.90f).coerceIn(0f, 1f) * 2.0f) else 0f
        val useLevel4 = s > 0.28f
        val offset3 = if (useLevel4) (((s - 0.28f) / 0.72f).coerceIn(0f, 1f) * 2.0f) else 0f
        val extraBounce1 = if (s > 0.52f) (((s - 0.52f) / 0.48f).coerceIn(0f, 1f) * 2.0f) else 0f
        val extraBounce2 = if (s > 0.74f) (((s - 0.74f) / 0.26f).coerceIn(0f, 1f) * 2.0f) else 0f
        val extraBounce3 = if (s > 0.88f) (((s - 0.88f) / 0.12f).coerceIn(0f, 1f) * 2.0f) else 0f
        return KawaseBlurParams(
            enabled = true,
            useLevel3 = useLevel3,
            useLevel4 = useLevel4,
            offset1 = offset1,
            offset2 = offset2,
            offset3 = offset3,
            extraBounce1Offset = extraBounce1,
            extraBounce2Offset = extraBounce2,
            extraBounce3Offset = extraBounce3,
        )
    }
}
