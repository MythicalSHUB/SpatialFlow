package com.codetrio.spatialflow.ui.library.recap.story.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion

/**
 * Window-space header geometry & color tokens measured on `RecapLibraryHub`
 * right before opening the Story so the text-only exit folds back onto the exact
 * Hub header box without ever dimming Library chrome or bottom navigation.
 */
@Immutable
data class RecapExitAnchors(
    val headerTopPx: Float,
    val headerBottomPx: Float,
    val headerCornerPx: Float,
    val headerTint: Color,
    val wordColor: Color
)

/**
 * Exit transition sub-curves running on a single `1150 ms` linear master clock.
 */
object RecapExitMotion {
    const val PAGE_COLUMN_CENTER_X: Float = 0.86f
    const val EXIT_DURATION_MS: Long = 1_150L
    const val CHROME_FADE_MS: Long = 300L
    const val BACKDROP_FADE_MS: Long = 260L
    const val AUDIO_STOP_MS: Long = 400L

    val Emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    private fun seg(t: Float, start: Float, end: Float): Float =
        ((t - start) / (end - start).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)

    /** Story chapters fade out over `0..0.45` so returning word plane takes focus cleanly. */
    fun sceneAlpha(exitProgress: Float): Float =
        1f - FastOutSlowInEasing.transform(seg(exitProgress, 0f, 0.45f))

    /** Active scene color drains smoothly into Hub header tint over `0..0.83`. */
    fun homeColor(exitProgress: Float): Float =
        FastOutSlowInEasing.transform(seg(exitProgress, 0f, 0.83f))

    /** Folding header clip sweeps `0..H -> headerTop..headerBottom` over `0.14..1.0`. */
    fun headerClip(exitProgress: Float): Float =
        Emphasized.transform(seg(exitProgress, 0.14f, 1f))

    /** Scrolling `"SPATIALFLOW"` rotates back to `90°` vertical column over `0.13..1.0`. */
    fun wordRotationDeg(exitProgress: Float, fromDeg: Float): Float =
        RecapMotion.lerp(fromDeg, 90f, Emphasized.transform(seg(exitProgress, 0.13f, 1f)))

    /** Plane center slides smoothly to the right-edge column `0.86f` over `0.13..1.0`. */
    fun wordCenterX(exitProgress: Float, fromX: Float): Float =
        RecapMotion.lerp(fromX, PAGE_COLUMN_CENTER_X, Emphasized.transform(seg(exitProgress, 0.13f, 1f)))

    /** Outer horizontal rows retreat cleanly over `0..0.50`. */
    fun outerRowFill(exitProgress: Float): Float =
        1f - FastOutSlowInEasing.transform(seg(exitProgress, 0f, 0.50f))

    /** Center `"SPATIALFLOW"` row stays filled if already visible, or slides in cleanly over `0.40..1.0`. */
    fun centerRowFill(exitProgress: Float, wordWasVisible: Boolean): Float =
        if (wordWasVisible) 1f else FastOutSlowInEasing.transform(seg(exitProgress, 0.40f, 1f))
}
