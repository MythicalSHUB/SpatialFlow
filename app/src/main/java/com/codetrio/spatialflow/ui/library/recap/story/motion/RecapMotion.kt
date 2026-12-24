package com.codetrio.spatialflow.ui.library.recap.story.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Single source of truth for EVERY Recap duration, transition half-width,
 * internal sub-beat offset, layout ratio, and easing curve.
 * Total autoplay duration is strictly 55,500 ms (55–56 s ceiling, <= 56,000 ms).
 */
object RecapMotion {
    // --- Scene Durations (data-heavy slides get more time than simple bridges) ---
    const val DUR_TUMBLE_INTRO_MS = 3_000L
    const val DUR_MONTAGE_SHRINK_MS = 1_800L
    const val DUR_TITLE_RING_MS = 3_800L
    const val DUR_ALBUM_WALL_MS = 6_800L
    const val DUR_STATEMENT_RIPPLE_MS = 6_000L
    const val DUR_SUPPORTING_STAT_MS = 2_600L
    const val DUR_TOP_TRACK_CARDS_MS = 4_800L
    const val DUR_OUTLINE_FRAME_PIP_MS = 6_200L
    const val DUR_CREW_INTRO_MS = 2_000L
    const val DUR_ARTIST_MARQUEE_CREW_MS = 4_600L
    const val DUR_ARTIST_LEGEND_MARQUEE_MS = 4_400L
    const val DUR_BLOB_CLUSTER_DISSOLVE_MS = 4_800L
    const val DUR_FINAL_SHARE_CARD_MS = 4_700L

    const val MAX_RECAP_DURATION_MS = 56_000L
    const val TOTAL_RECAP_DURATION_MS =
        DUR_TUMBLE_INTRO_MS +
            DUR_MONTAGE_SHRINK_MS +
            DUR_TITLE_RING_MS +
            DUR_ALBUM_WALL_MS +
            DUR_STATEMENT_RIPPLE_MS +
            DUR_SUPPORTING_STAT_MS +
            DUR_TOP_TRACK_CARDS_MS +
            DUR_OUTLINE_FRAME_PIP_MS +
            DUR_CREW_INTRO_MS +
            DUR_ARTIST_MARQUEE_CREW_MS +
            DUR_ARTIST_LEGEND_MARQUEE_MS +
            DUR_BLOB_CLUSTER_DISSOLVE_MS +
            DUR_FINAL_SHARE_CARD_MS

    // --- Fitted Cubic-Bezier Easings ---
    val HeadingSlideEasing: Easing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)
    val CardShrinkEasing: Easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val RingExpandEasing: Easing = CubicBezierEasing(0.55f, 0.0f, 0.85f, 0.35f)
    val RingConvergeEasing: Easing = CubicBezierEasing(0.20f, 0.95f, 0.30f, 1.0f)
    val WallZoomEasing: Easing = CubicBezierEasing(0.28f, 0.85f, 0.32f, 1.0f)
    val PipExpandEasing: Easing = CubicBezierEasing(0.35f, 0.0f, 0.20f, 1.0f)
    val WhiteBandRevealEasing: Easing = CubicBezierEasing(0.25f, 0.92f, 0.35f, 1.0f)
    val FadeCrossEasing: Easing = CubicBezierEasing(0.40f, 0.0f, 0.20f, 1.0f)
    val Linear: Easing = LinearEasing

    // --- Measured Scene Ratios (1:1 square album cards with clear chrome margins) ---
    const val SQUARE_CARD_TITLE_FRAC = 0.56f
    const val SQUARE_CARD_FINAL_FRAC = 0.53f
    const val SQUARE_CARD_OUTLINE_FRAC = 0.70f
    const val SQUARE_CARD_FEATURE_FRAC = 0.70f
    const val SQUARE_CARD_RIPPLE_FRAC = 0.48f
    const val SQUARE_CARD_ARTIST_FRAC = 0.68f
    const val SQUARE_CARD_TOP_ARTIST_FRAC = 0.76f

    const val TITLE_CARD_WIDTH_FRAC = SQUARE_CARD_TITLE_FRAC
    const val TITLE_CARD_HEIGHT_FRAC = 0.315f
    const val TITLE_CARD_CENTER_Y_FRAC = 0.50f
    const val TITLE_RING_WIDTH_FRAC = 0.88f
    const val TITLE_RING_HEIGHT_FRAC = 0.68f

    const val FINAL_CARD_WIDTH_FRAC = SQUARE_CARD_FINAL_FRAC
    const val FINAL_CARD_HEIGHT_FRAC = 0.298f
    const val FINAL_CARD_CENTER_Y_FRAC = 0.495f
    const val FINAL_RING_WIDTH_FRAC = 0.88f
    const val FINAL_RING_HEIGHT_FRAC = 0.68f

    const val OUTLINE_CARD_WIDTH_FRAC = SQUARE_CARD_OUTLINE_FRAC
    const val OUTLINE_CARD_HEIGHT_FRAC = 0.394f
    const val OUTLINE_CARD_CENTER_Y_FRAC = 0.43f
    const val OUTLINE_FRAME_WIDTH_FRAC = 0.86f
    const val OUTLINE_FRAME_HEIGHT_FRAC = 0.48f

    const val CREW_WHITE_TOP_HEIGHT_FRAC = 0.525f
    const val CREW_MARQUEE1_CENTER_Y_FRAC = 0.575f
    const val CREW_MARQUEE2_CENTER_Y_FRAC = 0.935f
    const val LEGEND_WHITE_BOTTOM_START_FRAC = 0.625f
    const val LEGEND_MARQUEE_CENTER_Y_FRAC = 0.575f
    const val RIPPLE_TILT_DEGREES = -8.0f
    const val RIPPLE_CYCLE_MS = 1_900f
    const val CARD_CORNER_RADIUS_DP = 16f

    // --- Scene 1: Tumble Intro ---
    const val TUMBLE_SETTLE_MS = 1_350L
    const val TUMBLE_GLYPH_STAGGER_MS = 55L
    const val OPENER_ROW_ENTER_START_MS = 140L
    const val OPENER_ROW_ENTER_END_MS = 1_150L
    const val OPENER_EXIT_LEAD_MS = 400L

    // --- Scene 2: Rapid Beat Montage & Shrink ---
    val MONTAGE_CUT_OFFSETS_MS = longArrayOf(0L, 260L, 480L, 680L, 860L, 1_020L, 1_240L, 1_480L)
    const val MONTAGE_SHRINK_START_MS = 1_020L

    // --- Scene 3: Title Ring ---
    const val TITLE_RING_ENTER_MS = 260L
    const val TITLE_TEXT_CROSSFADE_START_MS = 1_300L
    const val TITLE_TEXT_CROSSFADE_DUR_MS = 600L
    const val TITLE_RING_EXIT_START_MS = DUR_TITLE_RING_MS - 380L

    // --- Scene 4: Album Wall ---
    const val WALL_RING_FINISH_EXIT_MS = 420L
    const val WALL_DARKEN_START_MS = 0L
    const val WALL_DARKEN_END_MS = 720L
    const val WALL_ZOOM_START_MS = 300L
    const val WALL_ZOOM_END_MS = 3_200L
    const val WALL_THIN_START_MS = 3_200L
    const val WALL_THIN_END_MS = 4_200L
    const val WALL_CAPTION_START_MS = 4_000L
    const val WALL_CAPTION_DUR_MS = 550L
    const val WALL_DISPERSE_START_FRAC = 0.42f
    const val WALL_TITLE_START_FRAC = 0.48f
    const val WALL_PLAYS_START_FRAC = 0.56f
    const val WALL_OUTER_UNMOUNT_FRAC = 0.64f
    const val WALL_SCRIM_START_FRAC = 0.04f
    const val WALL_SCRIM_END_FRAC = 0.58f

    // --- Deterministic Cross-Scene Transition Overlap Windows (straddling boundary = endMs) ---
    const val TRANSITION_1_2_HALF_MS = 180L
    const val TRANSITION_2_3_HALF_MS = 160L
    const val TRANSITION_3_4_BEFORE_MS = 0L
    const val TRANSITION_3_4_AFTER_MS = 420L
    const val TRANSITION_4_5_HALF_MS = 210L
    const val TRANSITION_5_6_HALF_MS = 190L
    const val TRANSITION_6_7_HALF_MS = 180L
    const val TRANSITION_7_8_HALF_MS = 210L
    const val TRANSITION_8_9_HALF_MS = 210L
    const val TRANSITION_9_10_HALF_MS = 200L
    const val TRANSITION_10_11_HALF_MS = 220L
    const val TRANSITION_11_12_HALF_MS = 220L
    const val TRANSITION_12_13_HALF_MS = 180L

    // --- Internal Sub-Beat Overlaps ---
    const val MONTAGE_CUT_DISSOLVE_MS = 55L
    const val S5_AB_OVERLAP_MS = 320L
    const val S5_BC_OVERLAP_MS = 260L
    const val S7_OVERLAP_MS = 260L
    const val S8_ART_CROSSFADE_MS = 260L

    // --- Scene 5: Statement + High-Quality Ring Pop ---
    const val S5_HEADING1_END_MS = 1_200L
    const val S5_RIPPLE_START_MS = 1_200L
    const val S5_CONTENT_ENTER_DUR_MS = 820L

    // --- Scene 6: Supporting Stat ---
    const val S6_ENTER_DUR_MS = 560L

    // --- Scene 7: Top Track Cards ---
    const val S7_CARD1_END_MS = 1_850L
    const val S7_CARD2_END_MS = 3_650L
    const val S7_OUTRO_ENTER_MS = 780L

    // --- Scene 8: Centered High-Res Album Art Card ---
    const val S8_CARD_ENTER_MS = 680L
    const val S8_TEXT_ENTER_START_MS = 400L
    const val S8_TEXT_ENTER_DUR_MS = 620L

    // --- Scene 9: Crew Intro ---
    const val S9_HEADLINE_ENTER_MS = 740L

    // --- Scene 10: #2 Artist Single Portrait ---
    const val S10_CARD_ENTER_MS = 680L
    const val S10_TEXT_START_MS = 320L
    const val S10_TEXT_DUR_MS = 580L

    // --- Scene 11: Top Artist Single Portrait + Name Only ---
    const val S11_CARD_ENTER_MS = 760L
    const val S11_TEXT_START_MS = 340L
    const val S11_TEXT_DUR_MS = 580L

    // --- Scene 12: Heart Cluster Dissolve ---
    const val S12_DISSOLVE_START_MS = 1_300L
    const val S12_DISSOLVE_END_MS = 4_250L
    const val S12_HERO_START_MS = 3_200L
    const val S12_HERO_END_MS = 4_550L
    const val S12_TEXT_FADE_START_MS = 4_100L
    const val S12_TEXT_FADE_END_MS = 4_650L

    // --- Scene 13: Final Share Card ---
    const val S13_CONVERGE_START_MS = 80L
    const val S13_CONVERGE_DUR_MS = 650L
    const val S13_TEXT_FADE_START_MS = 670L
    const val S13_TEXT_FADE_DUR_MS = 480L

    // --- Audio Fade Envelope (perceptual squared curves) ---
    const val AUDIO_FADE_IN_MS = 1_400L
    const val AUDIO_FADE_OUT_MS = 900L
    const val AUDIO_CROSSFADE_OUT_MS = 450L

    // --- Shared Math Helpers ---
    fun segment(timeMs: Long, startMs: Long, endMs: Long): Float {
        if (endMs <= startMs) return if (timeMs >= endMs) 1f else 0f
        return ((timeMs - startMs).toFloat() / (endMs - startMs).toFloat()).coerceIn(0f, 1f)
    }

    fun easedSegment(timeMs: Long, startMs: Long, endMs: Long, easing: Easing): Float {
        return easing.transform(segment(timeMs, startMs, endMs))
    }

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * Smooth eased continuous ring phase so the Slide 5 ripple pulses organically
     * without harsh linear sawtooth snapping.
     */
    fun ringPopPhase(elapsedMs: Long, cycleMs: Float = RIPPLE_CYCLE_MS): Float {
        val raw = elapsedMs.coerceAtLeast(0L).toFloat() / cycleMs.coerceAtLeast(1f)
        val whole = kotlin.math.floor(raw)
        val frac = raw - whole
        val smooth = frac * frac * (3f - 2f * frac)
        return whole + (0.62f * frac + 0.38f * smooth)
    }

    /**
     * Gentle breathing scale used subtly on static holds so the canvas never feels frozen.
     */
    fun subtleBreath(timeMs: Long, periodMs: Float = 4_200f, amplitude: Float = 0.014f): Float {
        return 1f + amplitude * sin((timeMs / periodMs) * 2.0 * PI).toFloat()
    }

    fun subtleCos(timeMs: Long, periodMs: Float = 5_000f): Float {
        return cos((timeMs / periodMs) * 2.0 * PI).toFloat()
    }

    /**
     * Perceptual squared fade-in/fade-out curve (human hearing perceives loudness logarithmically,
     * so `t²` fades evenly without sounding abrupt at the start or dragging at the tail).
     */
    fun perceptualFade(progress: Float, fadeIn: Boolean): Float {
        val t = progress.coerceIn(0f, 1f)
        return if (fadeIn) t * t else (1f - t) * (1f - t)
    }

    /** Audio gain envelope [0f..1f] synced to [timeMs] using perceptual squared fades. */
    fun audioGainAt(
        timeMs: Long,
        totalMs: Long = com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene.TOTAL_DURATION_MS
    ): Float {
        val fadeIn = perceptualFade(segment(timeMs, 0L, AUDIO_FADE_IN_MS), fadeIn = true)
        val fadeOut = perceptualFade(segment(timeMs, totalMs - AUDIO_FADE_OUT_MS, totalMs), fadeIn = false)
        return (fadeIn * fadeOut).coerceIn(0f, 1f)
    }
}
