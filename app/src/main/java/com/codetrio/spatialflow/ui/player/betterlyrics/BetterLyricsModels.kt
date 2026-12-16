package com.codetrio.spatialflow.ui.player.betterlyrics

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * BetterLyrics Mini Player Layout Modes.
 * Extracted from BetterLyrics 3.0.1 (.blyrics-pip-shell and [data-layout="stage"]).
 */
enum class BetterLyricsLayoutMode {
    /**
     * Automatically picks SPLIT in wide/landscape viewports and STACKED in tall/portrait viewports.
     */
    AUTO,

    /**
     * Side-by-Side: 16:9 Video Player Card on Left (40-45%), Synced Lyrics Scroller on Right (55-60%).
     */
    SPLIT,

    /**
     * Stacked: 16:9 Video Player Card on Top, Synced Lyrics Scroller below.
     */
    STACKED,

    /**
     * Fullscreen Video with Floating Apple Music / BetterLyrics Frosted Glass Karaoke Plate.
     */
    STAGE_OVERLAY
}

/**
 * Styling tokens and CSS variable equivalents from BetterLyrics 3.0.1.
 */
@Immutable
data class BetterLyricsStyleTokens(
    val activeScale: Float = 1.08f,
    val activeOpacity: Float = 1.0f,
    val inactiveOpacity: Float = 0.35f,
    val translatedOpacity: Float = 0.60f,
    val topFadePercent: Float = 0.12f,
    val bottomFadePercent: Float = 0.16f,
    val marqueeFadePx: Dp = 20.dp,
    val videoAspect: Float = 16f / 9f,
    val cardCornerRadius: Dp = 18.dp,
    val controlDiscSize: Dp = 40.dp,
    val playPauseDiscSize: Dp = 50.dp,
    val karaokePlateCornerRadius: Dp = 16.dp,
    val karaokePlateBlur: Dp = 22.dp
)

