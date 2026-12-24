package com.codetrio.spatialflow.ui.library.recap.story.scenes

import android.util.SparseArray
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.motion.motionBlurY
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Deterministic cross-scene transition choreography shared 1:1 between live
 * 60/120 fps playback and offline 1080p60 MP4 export (zero `AnimatedContent` drift).
 */
enum class RecapTransitionStyle {
    WHIP_UP,           // 1 -> 2
    SHARED_CARD_RING,  // 2 -> 3
    RING_FLY_THROUGH,  // 3 -> 4
    WHIP_LEFT,         // 4 -> 5, 10 -> 11
    ZOOM_LIFT,         // 5 -> 6
    PUSH_UP,           // 6 -> 7
    ZOOM_THROUGH_DARK, // 7 -> 8
    CURTAIN_UP,        // 8 -> 9
    OVERLAY_LIFT,      // 9 -> 10
    CROSS_SCALE,       // 11 -> 12
    FINAL_CONVERGE     // 12 -> 13
}

@Immutable
data class RecapBoundarySpec(
    val outgoing: RecapScene,
    val incoming: RecapScene,
    val startMs: Long,
    val endMs: Long,
    val style: RecapTransitionStyle,
    val incomingBehind: Boolean = false
)

@Immutable
data class RecapTransitionWindow(
    val outgoing: RecapScene,
    val incoming: RecapScene,
    val progress: Float,
    val style: RecapTransitionStyle,
    val incomingBehind: Boolean
)

/** Static ordered table of all 12 scene boundaries straddling `RecapScene.endMs`. */
val RecapBoundarySpecs: List<RecapBoundarySpec> = listOf(
    RecapBoundarySpec(
        outgoing = RecapScene.TumbleIntro,
        incoming = RecapScene.MontageShrink,
        startMs = RecapScene.MontageShrink.startMs - RecapMotion.TRANSITION_1_2_HALF_MS,
        endMs = RecapScene.MontageShrink.startMs + RecapMotion.TRANSITION_1_2_HALF_MS,
        style = RecapTransitionStyle.WHIP_UP
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.MontageShrink,
        incoming = RecapScene.TitleRing,
        startMs = RecapScene.TitleRing.startMs - RecapMotion.TRANSITION_2_3_HALF_MS,
        endMs = RecapScene.TitleRing.startMs + RecapMotion.TRANSITION_2_3_HALF_MS,
        style = RecapTransitionStyle.SHARED_CARD_RING
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.TitleRing,
        incoming = RecapScene.AlbumWall,
        startMs = RecapScene.AlbumWall.startMs - RecapMotion.TRANSITION_3_4_BEFORE_MS,
        endMs = RecapScene.AlbumWall.startMs + RecapMotion.TRANSITION_3_4_AFTER_MS,
        style = RecapTransitionStyle.RING_FLY_THROUGH,
        incomingBehind = true
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.AlbumWall,
        incoming = RecapScene.StatementRipple,
        startMs = RecapScene.StatementRipple.startMs - RecapMotion.TRANSITION_4_5_HALF_MS,
        endMs = RecapScene.StatementRipple.startMs + RecapMotion.TRANSITION_4_5_HALF_MS,
        style = RecapTransitionStyle.WHIP_LEFT
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.StatementRipple,
        incoming = RecapScene.SupportingStat,
        startMs = RecapScene.SupportingStat.startMs - RecapMotion.TRANSITION_5_6_HALF_MS,
        endMs = RecapScene.SupportingStat.startMs + RecapMotion.TRANSITION_5_6_HALF_MS,
        style = RecapTransitionStyle.ZOOM_LIFT
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.SupportingStat,
        incoming = RecapScene.TopTrackCards,
        startMs = RecapScene.TopTrackCards.startMs - RecapMotion.TRANSITION_6_7_HALF_MS,
        endMs = RecapScene.TopTrackCards.startMs + RecapMotion.TRANSITION_6_7_HALF_MS,
        style = RecapTransitionStyle.PUSH_UP
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.TopTrackCards,
        incoming = RecapScene.OutlineFramePip,
        startMs = RecapScene.OutlineFramePip.startMs - RecapMotion.TRANSITION_7_8_HALF_MS,
        endMs = RecapScene.OutlineFramePip.startMs + RecapMotion.TRANSITION_7_8_HALF_MS,
        style = RecapTransitionStyle.ZOOM_THROUGH_DARK
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.OutlineFramePip,
        incoming = RecapScene.CrewIntro,
        startMs = RecapScene.CrewIntro.startMs - RecapMotion.TRANSITION_8_9_HALF_MS,
        endMs = RecapScene.CrewIntro.startMs + RecapMotion.TRANSITION_8_9_HALF_MS,
        style = RecapTransitionStyle.CURTAIN_UP
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.CrewIntro,
        incoming = RecapScene.ArtistMarqueeCrew,
        startMs = RecapScene.ArtistMarqueeCrew.startMs - RecapMotion.TRANSITION_9_10_HALF_MS,
        endMs = RecapScene.ArtistMarqueeCrew.startMs + RecapMotion.TRANSITION_9_10_HALF_MS,
        style = RecapTransitionStyle.OVERLAY_LIFT,
        incomingBehind = true
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.ArtistMarqueeCrew,
        incoming = RecapScene.ArtistLegendMarquee,
        startMs = RecapScene.ArtistLegendMarquee.startMs - RecapMotion.TRANSITION_10_11_HALF_MS,
        endMs = RecapScene.ArtistLegendMarquee.startMs + RecapMotion.TRANSITION_10_11_HALF_MS,
        style = RecapTransitionStyle.WHIP_LEFT
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.ArtistLegendMarquee,
        incoming = RecapScene.BlobClusterDissolve,
        startMs = RecapScene.BlobClusterDissolve.startMs - RecapMotion.TRANSITION_11_12_HALF_MS,
        endMs = RecapScene.BlobClusterDissolve.startMs + RecapMotion.TRANSITION_11_12_HALF_MS,
        style = RecapTransitionStyle.CROSS_SCALE
    ),
    RecapBoundarySpec(
        outgoing = RecapScene.BlobClusterDissolve,
        incoming = RecapScene.FinalShareCard,
        startMs = RecapScene.FinalShareCard.startMs - RecapMotion.TRANSITION_12_13_HALF_MS,
        endMs = RecapScene.FinalShareCard.startMs + RecapMotion.TRANSITION_12_13_HALF_MS,
        style = RecapTransitionStyle.FINAL_CONVERGE
    )
)

/**
 * Returns the active overlapping transition window at [timeMs], or `null` during steady holds.
 */
fun findTransitionWindow(timeMs: Long): RecapTransitionWindow? {
    val t = timeMs.coerceIn(0L, RecapScene.TOTAL_DURATION_MS)
    for (i in RecapBoundarySpecs.indices) {
        val spec = RecapBoundarySpecs[i]
        if (t in spec.startMs..spec.endMs) {
            return RecapTransitionWindow(
                outgoing = spec.outgoing,
                incoming = spec.incoming,
                progress = RecapMotion.segment(t, spec.startMs, spec.endMs),
                style = spec.style,
                incomingBehind = spec.incomingBehind
            )
        }
    }
    return null
}

private val CurtainShapeCache = SparseArray<Shape>()

private fun cachedCurtainTopRoundedShape(radiusPx: Float): Shape {
    val key = (radiusPx / 2f).roundToInt().coerceAtLeast(1) * 2
    synchronized(CurtainShapeCache) {
        CurtainShapeCache.get(key)?.let { return it }
        val r = key.toFloat()
        return object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                Outline.Rounded(
                    RoundRect(
                        rect = Rect(0f, 0f, size.width, size.height + r),
                        topLeft = CornerRadius(r),
                        topRight = CornerRadius(r)
                    )
                )
        }.also { CurtainShapeCache.put(key, it) }
    }
}

/**
 * Phase-deferred `graphicsLayer` outgoing transition transform keyed by [style] and [progress] lambda.
 * Removes full-screen blur FBO allocation on heavy photo/mosaic transitions (`WHIP_LEFT`,
 * `ZOOM_THROUGH_DARK`, `CROSS_SCALE`, `ZOOM_LIFT`, `PUSH_UP`, `OVERLAY_LIFT`).
 */
fun Modifier.outgoingTransition(style: RecapTransitionStyle, progress: () -> Float): Modifier = graphicsLayer {
    val p = progress().coerceIn(0f, 1f)
    val bell = sin(PI * p).toFloat()
    when (style) {
        RecapTransitionStyle.WHIP_UP -> {
            val e = RecapMotion.HeadingSlideEasing.transform(p)
            translationY = -e * size.height * 0.06f
            alpha = 1f - RecapMotion.FadeCrossEasing.transform(p)
            motionBlurY(bell * 8f)
        }

        RecapTransitionStyle.SHARED_CARD_RING -> {
            alpha = 1f - RecapMotion.FadeCrossEasing.transform(((p - 0.35f) / 0.65f).coerceIn(0f, 1f))
        }

        RecapTransitionStyle.RING_FLY_THROUGH -> Unit

        RecapTransitionStyle.WHIP_LEFT -> {
            val e = RecapMotion.HeadingSlideEasing.transform(p)
            translationX = -e * size.width * 0.30f
            alpha = (1f - RecapMotion.FadeCrossEasing.transform(p)).coerceIn(0f, 1f)
        }

        RecapTransitionStyle.ZOOM_LIFT -> {
            val e = RecapMotion.FadeCrossEasing.transform(p)
            translationY = -e * size.height * 0.05f
            val s = RecapMotion.lerp(1f, 0.96f, e)
            scaleX = s
            scaleY = s
            alpha = 1f - e
        }

        RecapTransitionStyle.PUSH_UP -> {
            val e = RecapMotion.CardShrinkEasing.transform(p)
            translationY = -e * size.height * 0.14f
            alpha = 1f - RecapMotion.FadeCrossEasing.transform(p)
        }

        RecapTransitionStyle.ZOOM_THROUGH_DARK -> {
            val e = RecapMotion.RingConvergeEasing.transform(p)
            val s = RecapMotion.lerp(1f, 1.32f, e)
            scaleX = s
            scaleY = s
            alpha = 1f - RecapMotion.FadeCrossEasing.transform(p)
        }

        RecapTransitionStyle.CURTAIN_UP -> {
            val e = RecapMotion.WhiteBandRevealEasing.transform(p)
            val s = RecapMotion.lerp(1f, 0.92f, e)
            scaleX = s
            scaleY = s
            alpha = 1f - e * 0.55f
        }

        RecapTransitionStyle.OVERLAY_LIFT -> {
            val e = RecapMotion.HeadingSlideEasing.transform(p)
            translationY = -e * size.height * 0.18f
            alpha = 1f - RecapMotion.FadeCrossEasing.transform(p)
        }

        RecapTransitionStyle.CROSS_SCALE -> {
            val e = RecapMotion.FadeCrossEasing.transform(p)
            translationY = e * size.height * 0.06f
            val s = RecapMotion.lerp(1f, 0.95f, e)
            scaleX = s
            scaleY = s
            alpha = 1f - e
        }

        RecapTransitionStyle.FINAL_CONVERGE -> {
            alpha = 1f - ((p - 0.65f) / 0.35f).coerceIn(0f, 1f)
        }
    }
}

/**
 * Phase-deferred `graphicsLayer` incoming transition transform keyed by [style] and [progress] lambda.
 * Keeps subtle capped GPU blur strictly on `WHIP_UP` and `CURTAIN_UP` edge slides.
 */
fun Modifier.incomingTransition(style: RecapTransitionStyle, progress: () -> Float): Modifier = graphicsLayer {
    val p = progress().coerceIn(0f, 1f)
    val bell = sin(PI * p).toFloat()
    when (style) {
        RecapTransitionStyle.WHIP_UP -> {
            val e = RecapMotion.RingExpandEasing.transform(p)
            val s = RecapMotion.lerp(1.12f, 1.0f, RecapMotion.HeadingSlideEasing.transform(p))
            scaleX = s
            scaleY = s
            alpha = RecapMotion.FadeCrossEasing.transform(p).coerceAtLeast(e * 0.35f)
            motionBlurY(bell * 8f)
        }

        RecapTransitionStyle.SHARED_CARD_RING -> {
            alpha = RecapMotion.FadeCrossEasing.transform(p)
        }

        RecapTransitionStyle.RING_FLY_THROUGH -> Unit

        RecapTransitionStyle.WHIP_LEFT -> {
            val e = RecapMotion.HeadingSlideEasing.transform(p)
            translationX = (1f - e) * size.width * 0.30f
            alpha = RecapMotion.FadeCrossEasing.transform((p * 1.45f).coerceIn(0f, 1f))
        }

        RecapTransitionStyle.ZOOM_LIFT -> {
            val e = RecapMotion.FadeCrossEasing.transform(p)
            val s = RecapMotion.lerp(1.08f, 1.0f, e)
            scaleX = s
            scaleY = s
            alpha = e
        }

        RecapTransitionStyle.PUSH_UP -> {
            val e = RecapMotion.CardShrinkEasing.transform(p)
            translationY = (1f - e) * size.height * 0.16f
            alpha = RecapMotion.FadeCrossEasing.transform((p * 1.35f).coerceIn(0f, 1f))
        }

        RecapTransitionStyle.ZOOM_THROUGH_DARK -> {
            val e = RecapMotion.RingConvergeEasing.transform(p)
            val s = RecapMotion.lerp(1.12f, 1.0f, e)
            scaleX = s
            scaleY = s
            alpha = RecapMotion.FadeCrossEasing.transform(p)
        }

        RecapTransitionStyle.CURTAIN_UP -> {
            val e = RecapMotion.WhiteBandRevealEasing.transform(p)
            translationY = (1f - e) * size.height * 0.85f
            val cornerPx = 26.dp.toPx() * (1f - e)
            if (cornerPx > 1f) {
                clip = true
                shape = cachedCurtainTopRoundedShape(cornerPx)
            }
            motionBlurY(bell * 8f)
        }

        RecapTransitionStyle.OVERLAY_LIFT -> {
            val e = RecapMotion.HeadingSlideEasing.transform(p)
            val s = RecapMotion.lerp(1.05f, 1.0f, e)
            scaleX = s
            scaleY = s
        }

        RecapTransitionStyle.CROSS_SCALE -> {
            val e = RecapMotion.FadeCrossEasing.transform(p)
            val s = RecapMotion.lerp(1.06f, 1.0f, e)
            scaleX = s
            scaleY = s
            alpha = e
        }

        RecapTransitionStyle.FINAL_CONVERGE -> {
            alpha = RecapMotion.FadeCrossEasing.transform(p)
        }
    }
}
