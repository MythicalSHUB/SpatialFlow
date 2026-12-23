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
    val useExtraLevel3Pass: Boolean,
    val offset1: Float,
    val offset2: Float,
    val offset3: Float,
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
     * Maps normalized blur strength (`0f..1f`) to Dual-Kawase pyramid offsets capped cleanly at
     * `<= 1.65f` so adjacent bilinear taps always overlap (zero box/comb artifacts at any strength).
     */
    fun kawaseBlurParamsForStrength(blurStrength: Float): KawaseBlurParams {
        val s = blurStrength.coerceIn(0f, 1f)
        if (s <= 0.01f) {
            return KawaseBlurParams(
                enabled = false,
                useLevel3 = false,
                useExtraLevel3Pass = false,
                offset1 = 0f,
                offset2 = 0f,
                offset3 = 0f,
            )
        }
        val offset1 = 0.15f + s * 1.45f
        val useLevel3 = s > 0.20f
        val offset2 = if (useLevel3) (((s - 0.20f) / 0.80f).coerceIn(0f, 1f) * 1.65f) else 0f
        val useExtraLevel3Pass = s > 0.55f
        val offset3 = if (useExtraLevel3Pass) (((s - 0.55f) / 0.45f).coerceIn(0f, 1f) * 1.45f) else 0f
        return KawaseBlurParams(
            enabled = true,
            useLevel3 = useLevel3,
            useExtraLevel3Pass = useExtraLevel3Pass,
            offset1 = offset1,
            offset2 = offset2,
            offset3 = offset3,
        )
    }
}
