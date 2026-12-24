package com.codetrio.spatialflow.ui.library.recap.story.scenes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette

/**
 * Deterministic 13-scene renderer shared 1:1 between live interactive playback
 * and offline PNG / 1080p60 9:16 MP4 export.
 *
 * Uses `derivedStateOf` to switch scenes/windows ONLY on actual boundary crossings,
 * keeping steady-hold frames at **zero recompositions** while all motion evaluates
 * strictly inside Draw / `graphicsLayer` lambdas.
 */
@Composable
fun RecapStoryStage(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    isExporting: Boolean = false,
    modifier: Modifier = Modifier
) {
    // Only recomposes when the active scene or transition-active flag actually flips (<= 25× in 46s!)
    val activeBoundary by remember(timeMs) {
        derivedStateOf {
            val w = findTransitionWindow(timeMs().coerceIn(0L, RecapScene.TOTAL_DURATION_MS))
            w?.let { it.outgoing to it.incoming }
        }
    }
    val activeScene by remember(timeMs) {
        derivedStateOf {
            RecapScene.sceneAt(timeMs().coerceIn(0L, RecapScene.TOTAL_DURATION_MS))
        }
    }

    val boundary = activeBoundary
    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        if (boundary != null) {
            val (outgoing, incoming) = boundary
            val spec = remember(outgoing, incoming) {
                RecapBoundarySpecs.firstOrNull { it.outgoing == outgoing && it.incoming == incoming }
            }
            if (spec != null) {
                val outgoingModifier = Modifier.outgoingTransition(spec.style) {
                    val t = timeMs().coerceIn(0L, RecapScene.TOTAL_DURATION_MS)
                    ((t - spec.startMs).toFloat() / (spec.endMs - spec.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                }
                val incomingModifier = Modifier.incomingTransition(spec.style) {
                    val t = timeMs().coerceIn(0L, RecapScene.TOTAL_DURATION_MS)
                    ((t - spec.startMs).toFloat() / (spec.endMs - spec.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                }
                val isTitleExit = spec.style == RecapTransitionStyle.RING_FLY_THROUGH &&
                    outgoing == RecapScene.TitleRing

                if (spec.incomingBehind) {
                    RenderRecapScene(
                        scene = incoming,
                        data = data,
                        palette = palette,
                        timeMs = timeMs,
                        isExporting = isExporting,
                        modifier = incomingModifier
                    )
                    RenderRecapScene(
                        scene = outgoing,
                        data = data,
                        palette = palette,
                        timeMs = timeMs,
                        isExporting = isExporting,
                        showTitleGradient = !isTitleExit,
                        fadeTitleCardOnExit = isTitleExit,
                        modifier = outgoingModifier
                    )
                } else {
                    RenderRecapScene(
                        scene = outgoing,
                        data = data,
                        palette = palette,
                        timeMs = timeMs,
                        isExporting = isExporting,
                        modifier = outgoingModifier
                    )
                    RenderRecapScene(
                        scene = incoming,
                        data = data,
                        palette = palette,
                        timeMs = timeMs,
                        isExporting = isExporting,
                        modifier = incomingModifier
                    )
                }
            }
        } else {
            RenderRecapScene(
                scene = activeScene,
                data = data,
                palette = palette,
                timeMs = timeMs,
                isExporting = isExporting
            )
        }
    }
}

@Composable
private fun RenderRecapScene(
    scene: RecapScene,
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    isExporting: Boolean,
    showTitleGradient: Boolean = true,
    fadeTitleCardOnExit: Boolean = false,
    modifier: Modifier = Modifier
) {
    when (scene) {
        RecapScene.TumbleIntro -> TumbleIntroScene(data, palette, timeMs, modifier)
        RecapScene.MontageShrink -> MontageShrinkScene(data, palette, timeMs, modifier)
        RecapScene.TitleRing -> TitleRingScene(
            data = data,
            palette = palette,
            timeMs = timeMs,
            showGradientBackdrop = showTitleGradient,
            fadeCardOnExit = fadeTitleCardOnExit,
            modifier = modifier
        )
        RecapScene.AlbumWall -> AlbumWallScene(data, palette, timeMs, modifier)
        RecapScene.StatementRipple -> StatementRippleScene(data, palette, timeMs, isExporting, modifier)
        RecapScene.SupportingStat -> SupportingStatScene(data, palette, timeMs, modifier)
        RecapScene.TopTrackCards -> TopTrackCardsScene(data, palette, timeMs, modifier)
        RecapScene.OutlineFramePip -> OutlineFramePipScene(data, palette, timeMs, modifier)
        RecapScene.CrewIntro -> CrewIntroScene(data, palette, timeMs, modifier)
        RecapScene.ArtistMarqueeCrew -> ArtistMarqueeCrewScene(data, palette, timeMs, modifier)
        RecapScene.ArtistLegendMarquee -> ArtistLegendMarqueeScene(data, palette, timeMs, modifier)
        RecapScene.BlobClusterDissolve -> BlobClusterDissolveScene(data, palette, timeMs, modifier)
        RecapScene.FinalShareCard -> FinalShareCardScene(data, palette, timeMs, modifier)
    }
}
