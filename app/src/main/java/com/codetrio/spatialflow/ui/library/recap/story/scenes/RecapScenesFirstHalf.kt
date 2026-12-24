package com.codetrio.spatialflow.ui.library.recap.story.scenes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.ui.library.recap.story.components.GradientDisplayText
import com.codetrio.spatialflow.ui.library.recap.story.components.MaterialShapeBgAccent
import com.codetrio.spatialflow.ui.library.recap.story.components.RECAP_TILE_ART_PX
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapArtworkCard
import com.codetrio.spatialflow.ui.library.recap.story.components.SingleLineFitText
import com.codetrio.spatialflow.ui.library.recap.story.components.SlideFromRightHeadline
import com.codetrio.spatialflow.ui.library.recap.story.components.SpatialFlowOpenerScene
import com.codetrio.spatialflow.ui.library.recap.story.components.StadiumTitleRing
import com.codetrio.spatialflow.ui.library.recap.story.components.TiledGlyphBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.components.cachedRecapRoundedShape
import com.codetrio.spatialflow.ui.library.recap.story.components.fitRecapStage9x16
import com.codetrio.spatialflow.ui.library.recap.story.components.fitTitleRingStage
import com.codetrio.spatialflow.ui.library.recap.story.components.squareBounds
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.shaders.NestedRectRippleShaderBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.shaders.RecapGradientBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapDisplayWideFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapHeadlineFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexDisplay
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Viewport-covering outer tile coordinates for [AlbumWallScene] (17 outer + 1 center hero = 18 total).
 */
internal val AlbumWallOuterCoords: List<Pair<Int, Int>> = buildList {
    for (c in -1..1) {
        for (r in -2..2) {
            if (c == 0 && r == 0) continue
            add(c to r)
        }
    }
    add(2 to 1)
    add(2 to 2)
    add(0 to 3)
}

/**
 * Scene 1: SpatialFlow M3 Expressive opener tinted by #1 song palette.
 */
@Composable
fun TumbleIntroScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    SpatialFlowOpenerScene(
        data = data,
        palette = palette,
        timeMs = timeMs,
        durationMs = RecapScene.TumbleIntro.durationMs,
        modifier = modifier
    )
}

/**
 * Scene 2: Rapid beat-cut full-bleed montage -> intro gradient with shrinking card
 * locked onto `data.topTrack.artwork` for a seamless Scene 2 -> 3 handoff.
 */
@Composable
fun MontageShrinkScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val pool = data.galleryPool
    val cuts = RecapMotion.MONTAGE_CUT_OFFSETS_MS

    val inShrinkPhase by remember(timeMs) {
        derivedStateOf {
            (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L) >= RecapMotion.MONTAGE_SHRINK_START_MS
        }
    }
    val activeCutIdx by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L)
            var idx = 0
            for (i in cuts.indices) {
                if (localMs >= cuts[i]) idx = i
            }
            idx
        }
    }
    val showPrevShrink by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L)
            localMs < RecapMotion.MONTAGE_SHRINK_START_MS + 110L
        }
    }
    val showPrevCut by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L)
            val idx = activeCutIdx
            idx > 0 && localMs < cuts[idx] + RecapMotion.MONTAGE_CUT_DISSOLVE_MS
        }
    }

    val artIdx = (activeCutIdx + 1) % pool.size
    val prevArtIdx = activeCutIdx % pool.size
    val cutStartMs = cuts[activeCutIdx]

    Box(modifier = modifier.fillMaxSize()) {
        if (inShrinkPhase) {
            RecapGradientBackdrop(
                topColor = palette.intro.topBg,
                midColor = palette.intro.midBg,
                bottomColor = palette.intro.bottomBg
            )
            if (showPrevShrink) {
                RecapArtworkCard(
                    artwork = pool[prevArtIdx],
                    cornerRadius = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L)
                            val cardFadeIn = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.MONTAGE_SHRINK_START_MS,
                                RecapMotion.MONTAGE_SHRINK_START_MS + 110L,
                                RecapMotion.FadeCrossEasing
                            )
                            alpha = 1f - cardFadeIn
                        }
                )
            }
            Box(modifier = Modifier.fillMaxSize().fitTitleRingStage()) {
                RecapArtworkCard(
                    artwork = data.topTrack.artwork,
                    cornerRadius = RecapMotion.CARD_CORNER_RADIUS_DP.dp,
                    showProceduralLabel = false,
                    highResSizePx = 1080,
                    modifier = Modifier
                        .squareBounds(
                            cxFrac = 0.5f,
                            cyFrac = RecapMotion.TITLE_CARD_CENTER_Y_FRAC,
                            sizeFrac = RecapMotion.SQUARE_CARD_TITLE_FRAC
                        )
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L)
                            val shrinkP = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.MONTAGE_SHRINK_START_MS,
                                RecapScene.MontageShrink.durationMs,
                                RecapMotion.CardShrinkEasing
                            )
                            val s = RecapMotion.lerp(1.65f, 1f, shrinkP)
                            scaleX = s
                            scaleY = s
                        }
                        .shadow(12.dp, shape = cachedRecapRoundedShape(RecapMotion.CARD_CORNER_RADIUS_DP))
                )
            }
        } else {
            if (showPrevCut) {
                RecapArtworkCard(
                    artwork = pool[prevArtIdx],
                    cornerRadius = 0.dp,
                    showProceduralLabel = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
            RecapArtworkCard(
                artwork = pool[artIdx],
                cornerRadius = 0.dp,
                showProceduralLabel = false,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.MontageShrink.startMs).coerceAtLeast(0L)
                        val cutDissolve = if (activeCutIdx > 0) {
                            RecapMotion.easedSegment(
                                localMs,
                                cutStartMs,
                                cutStartMs + RecapMotion.MONTAGE_CUT_DISSOLVE_MS,
                                RecapMotion.FadeCrossEasing
                            )
                        } else {
                            1f
                        }
                        val s = RecapMotion.lerp(1.04f, 1.0f, (localMs % 260L) / 260f)
                        scaleX = s
                        scaleY = s
                        alpha = cutDissolve
                    }
            )
        }
    }
}

/**
 * Scene 3: Dynamic gradient + stadium-warped "20 / RECAP / RECAP / 26" ring.
 */
@Composable
fun TitleRingScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    showGradientBackdrop: Boolean = true,
    fadeCardOnExit: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (showGradientBackdrop) {
            RecapGradientBackdrop(
                topColor = palette.intro.topBg,
                midColor = palette.intro.midBg,
                bottomColor = palette.intro.bottomBg
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = timeMs()
                    val localMs = (t - RecapScene.TitleRing.startMs).coerceAtLeast(0L)
                    val enterP = RecapMotion.easedSegment(localMs, 0L, RecapMotion.TITLE_RING_ENTER_MS, RecapMotion.FadeCrossEasing)
                    val exitP = RecapMotion.easedSegment(
                        localMs,
                        RecapMotion.TITLE_RING_EXIT_START_MS,
                        RecapScene.TitleRing.durationMs + 300L,
                        RecapMotion.RingExpandEasing
                    )
                    val s = RecapMotion.lerp(1.06f, 1.0f, enterP) + exitP * 1.35f
                    scaleX = s
                    scaleY = s
                    alpha = (enterP * (1f - exitP * 1.25f)).coerceIn(0f, 1f)
                }
        ) {
            StadiumTitleRing(
                yearPrefix = data.yearPrefix,
                yearSuffix = data.shortYear,
                sideWord = "RECAP",
                inkColor = palette.intro.ringInk,
                cutoutColor = palette.intro.bottomBg,
                cardWidthFrac = RecapMotion.SQUARE_CARD_TITLE_FRAC,
                cardHeightFrac = RecapMotion.TITLE_CARD_HEIGHT_FRAC,
                isSquareCard = true,
                ringWidthFrac = RecapMotion.TITLE_RING_WIDTH_FRAC,
                ringHeightFrac = RecapMotion.TITLE_RING_HEIGHT_FRAC,
                centerYFrac = RecapMotion.TITLE_CARD_CENTER_Y_FRAC,
                showPinwheel = false
            )
        }

        Box(modifier = Modifier.fillMaxSize().fitTitleRingStage()) {
            Box(
                modifier = Modifier
                    .squareBounds(
                        cxFrac = 0.5f,
                        cyFrac = RecapMotion.TITLE_CARD_CENTER_Y_FRAC,
                        sizeFrac = RecapMotion.SQUARE_CARD_TITLE_FRAC
                    )
                    .graphicsLayer {
                        if (fadeCardOnExit) {
                            val localMs = (timeMs() - RecapScene.TitleRing.startMs).coerceAtLeast(0L)
                            val exitP = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.TITLE_RING_EXIT_START_MS,
                                RecapScene.TitleRing.durationMs + 300L,
                                RecapMotion.RingExpandEasing
                            )
                            alpha = (1f - exitP * 1.45f).coerceIn(0f, 1f)
                            val s = RecapMotion.lerp(1.0f, 1.08f, exitP)
                            scaleX = s
                            scaleY = s
                        }
                    }
            ) {
                RecapArtworkCard(
                    artwork = data.topTrack.artwork,
                    cornerRadius = RecapMotion.CARD_CORNER_RADIUS_DP.dp,
                    showProceduralLabel = false,
                    highResSizePx = 1080,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.58f),
                                    0.28f to Color.Black.copy(alpha = 0.14f),
                                    0.68f to Color.Black.copy(alpha = 0.20f),
                                    1.0f to Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = 14.dp, start = 12.dp, end = 12.dp)
                ) {
                    SingleLineFitText(
                        text = data.appName,
                        maxFontSize = 13.sp,
                        minFontSize = 9.sp,
                        style = TextStyle(
                            fontFamily = RecapDisplayWideFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = palette.intro.innerCardText,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.TitleRing.startMs).coerceAtLeast(0L)
                                val textCross = RecapMotion.easedSegment(
                                    localMs,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS + RecapMotion.TITLE_TEXT_CROSSFADE_DUR_MS,
                                    RecapMotion.FadeCrossEasing
                                )
                                alpha = (1f - textCross * 2.2f).coerceIn(0f, 1f)
                            }
                    )
                    SingleLineFitText(
                        text = data.topArtist.name.uppercase(),
                        maxFontSize = 13.sp,
                        minFontSize = 9.sp,
                        style = TextStyle(
                            fontFamily = RecapDisplayWideFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.TitleRing.startMs).coerceAtLeast(0L)
                                val textCross = RecapMotion.easedSegment(
                                    localMs,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS + RecapMotion.TITLE_TEXT_CROSSFADE_DUR_MS,
                                    RecapMotion.FadeCrossEasing
                                )
                                alpha = ((textCross - 0.52f) * 2.1f).coerceIn(0f, 1f)
                            }
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 14.dp, start = 12.dp, end = 12.dp)
                ) {
                    SingleLineFitText(
                        text = "MUSIC",
                        maxFontSize = 14.sp,
                        minFontSize = 9.sp,
                        style = TextStyle(
                            fontFamily = RecapDisplayWideFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            color = palette.intro.innerCardText,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.TitleRing.startMs).coerceAtLeast(0L)
                                val textCross = RecapMotion.easedSegment(
                                    localMs,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS + RecapMotion.TITLE_TEXT_CROSSFADE_DUR_MS,
                                    RecapMotion.FadeCrossEasing
                                )
                                alpha = (1f - textCross * 2.2f).coerceIn(0f, 1f)
                            }
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.TitleRing.startMs).coerceAtLeast(0L)
                                val textCross = RecapMotion.easedSegment(
                                    localMs,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS,
                                    RecapMotion.TITLE_TEXT_CROSSFADE_START_MS + RecapMotion.TITLE_TEXT_CROSSFADE_DUR_MS,
                                    RecapMotion.FadeCrossEasing
                                )
                                alpha = ((textCross - 0.52f) * 2.1f).coerceIn(0f, 1f)
                            }
                    ) {
                        SingleLineFitText(
                            text = data.topTrack.title,
                            stripTitleTags = true,
                            maxFontSize = 17.sp,
                            minFontSize = 10.sp,
                            style = TextStyle(
                                fontFamily = RecapHeadlineFont,
                                fontWeight = FontWeight.Black,
                                fontSize = 17.sp,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        SingleLineFitText(
                            text = "RECAP ${data.year}",
                            maxFontSize = 10.sp,
                            minFontSize = 8.sp,
                            style = TextStyle(
                                fontFamily = RecapDisplayWideFont,
                                fontWeight = FontWeight.Black,
                                fontSize = 10.sp,
                                color = palette.intro.innerCardText,
                                textAlign = TextAlign.Center
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.wallTileFixedSquare(fracOf401: Float): Modifier = this.layout { measurable, constraints ->
    val w = constraints.maxWidth.coerceAtLeast(1)
    val side = (w * (fracOf401 / 401f)).roundToInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(w, constraints.maxHeight) {
        placeable.place(0, 0)
    }
}

private fun Modifier.wallLabelPlacement(yOf874: Float): Modifier = this.layout { measurable, constraints ->
    val w = constraints.maxWidth.coerceAtLeast(1)
    val h = constraints.maxHeight.coerceAtLeast(1)
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = 0))
    layout(w, h) {
        val y = (h * (yOf874 / 874f)).roundToInt()
        placeable.place(0, y)
    }
}

/**
 * Scene 4 (`AlbumWallScene`): Uniformly scaled -15° album wall + #1 song pick & play count.
 */
@Composable
fun AlbumWallScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val pool = data.galleryPool
    val n = pool.size.coerceAtLeast(1)
    val hero = data.topTrack
    val tiltDeg = -15f
    val rad = remember { Math.toRadians(tiltDeg.toDouble()) }
    val cosT = remember { cos(rad).toFloat() }
    val sinT = remember { sin(rad).toFloat() }

    val outerTilesVisible by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
            (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()) <= RecapMotion.WALL_OUTER_UNMOUNT_FRAC
        }
    }
    val scrimVisible by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
            val p = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
            p in RecapMotion.WALL_SCRIM_START_FRAC..RecapMotion.WALL_SCRIM_END_FRAC
        }
    }
    val titleVisible by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
            (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()) >= RecapMotion.WALL_TITLE_START_FRAC
        }
    }
    val playsVisible by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
            (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()) >= RecapMotion.WALL_PLAYS_START_FRAC
        }
    }
    val wallDarkening by remember(timeMs) {
        derivedStateOf {
            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
            localMs < RecapMotion.WALL_DARKEN_END_MS
        }
    }

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        RecapGradientBackdrop(
            topColor = palette.dark.topBg,
            midColor = palette.dark.midBg,
            bottomColor = palette.dark.bottomBg
        )
        if (wallDarkening) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                        val darkenP = RecapMotion.easedSegment(
                            localMs,
                            RecapMotion.WALL_DARKEN_START_MS,
                            RecapMotion.WALL_DARKEN_END_MS,
                            RecapMotion.FadeCrossEasing
                        )
                        alpha = 1f - darkenP
                    }
            ) {
                RecapGradientBackdrop(
                    topColor = palette.intro.topBg,
                    midColor = palette.intro.midBg,
                    bottomColor = palette.intro.bottomBg
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                    alpha = RecapMotion.easedSegment(
                        localMs,
                        RecapMotion.WALL_DARKEN_START_MS,
                        RecapMotion.WALL_DARKEN_END_MS,
                        RecapMotion.FadeCrossEasing
                    )
                }
        ) {
            StadiumTitleRing(
                yearPrefix = data.yearPrefix,
                yearSuffix = data.shortYear,
                sideWord = "RECAP",
                inkColor = palette.dark.glyphColor,
                cutoutColor = Color.Transparent,
                cardWidthFrac = RecapMotion.SQUARE_CARD_TITLE_FRAC,
                cardHeightFrac = RecapMotion.TITLE_CARD_HEIGHT_FRAC,
                isSquareCard = true,
                ringWidthFrac = RecapMotion.TITLE_RING_WIDTH_FRAC * 1.12f,
                ringHeightFrac = RecapMotion.TITLE_RING_HEIGHT_FRAC * 1.10f,
                centerYFrac = RecapMotion.TITLE_CARD_CENTER_Y_FRAC,
                outlineOnly = true,
                outlineStrokeDp = 1.1f,
                showPinwheel = false
            )
        }

        Box(modifier = Modifier.fillMaxSize().fitRecapStage9x16()) {
            if (outerTilesVisible) {
                AlbumWallOuterCoords.forEach { (c, r) ->
                    val artIdx = Math.floorMod(c * 7 + r + 3, n)
                    RecapArtworkCard(
                        artwork = pool[artIdx],
                        cornerRadius = 26.dp,
                        showProceduralLabel = false,
                        decodeSizePx = RECAP_TILE_ART_PX,
                        modifier = Modifier
                            .wallTileFixedSquare(234f)
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                                val progress = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
                                val fadeOut = 1f - RecapMotion.FadeCrossEasing.transform(
                                    ((progress - RecapMotion.WALL_DISPERSE_START_FRAC) / 0.22f).coerceIn(0f, 1f)
                                )
                                if (fadeOut <= 0.004f) {
                                    alpha = 0f
                                    return@graphicsLayer
                                }
                                val tilePx = size.width
                                val w = tilePx * (401f / 234f)
                                val h = w * (16f / 9f)
                                val pitchPx = (246f / 401f) * w
                                val cx = (190f / 401f) * w
                                val cy = (330f / 874f) * h
                                val drift = (if (c % 2 == 0) -1f else 1f) * pitchPx * 0.35f * ((progress / 0.56f).coerceIn(0f, 1f))
                                val colDelay = abs(c) * 0.028f
                                val enter = RecapMotion.HeadingSlideEasing.transform(((progress - colDelay) / 0.24f).coerceIn(0f, 1f))
                                val disperse = RecapMotion.RingExpandEasing.transform(
                                    ((progress - RecapMotion.WALL_DISPERSE_START_FRAC) / 0.24f).coerceIn(0f, 1f)
                                )
                                val gx = c * pitchPx
                                val gy = (r + if (c % 2 != 0) 0.5f else 0f) * pitchPx + drift
                                val bx = cx + gx * cosT - gy * sinT
                                val by = cy + gx * sinT + gy * cosT
                                val dist = hypot(bx - cx, by - cy).coerceAtLeast(1f)
                                translationX = bx - tilePx * 0.5f + (1f - enter) * w * 0.5f + (bx - cx) / dist * w * 0.9f * disperse
                                translationY = by - tilePx * 0.5f + (by - cy) / dist * h * 0.6f * disperse
                                rotationZ = tiltDeg + disperse * (if (c >= 0) 8f else -8f)
                                val sc = RecapMotion.lerp(0.88f, 1f, enter) * (1f - 0.15f * disperse)
                                scaleX = sc
                                scaleY = sc
                                alpha = enter * fadeOut * 0.94f
                            }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .wallTileFixedSquare(268f)
                    .graphicsLayer {
                        val t = timeMs()
                        val localMs = (t - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                        val progress = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
                        val heroSize = size.width
                        val w = heroSize * (401f / 268f)
                        val h = w * (16f / 9f)
                        val tilePx = (234f / 401f) * w
                        val pitchPx = (246f / 401f) * w
                        val cx = (190f / 401f) * w
                        val cy = (330f / 874f) * h
                        val enter = RecapMotion.HeadingSlideEasing.transform((progress / 0.22f).coerceIn(0f, 1f))
                        val morph = RecapMotion.HeadingSlideEasing.transform(
                            ((progress - RecapMotion.WALL_DISPERSE_START_FRAC) / 0.24f).coerceIn(0f, 1f)
                        )
                        val gy = -pitchPx * 0.35f * ((progress / 0.56f).coerceIn(0f, 1f))
                        val gridX = cx - gy * sinT
                        val gridY = cy + gy * cosT
                        val breathe = 1f + 0.012f * sin(t / 550.0).toFloat() * morph
                        val nowSize = RecapMotion.lerp(tilePx, heroSize, morph) * breathe
                        translationX = RecapMotion.lerp(gridX, (200.5f / 401f) * w, morph) - heroSize * 0.5f + (1f - enter) * w * 0.5f
                        translationY = RecapMotion.lerp(gridY, (248f / 874f) * h, morph) - heroSize * 0.5f
                        scaleX = nowSize / heroSize
                        scaleY = nowSize / heroSize
                        rotationZ = tiltDeg * (1f - morph)
                        shape = cachedRecapRoundedShape(32f)
                        clip = true
                        alpha = enter
                    }
            ) {
                RecapArtworkCard(
                    artwork = hero.artwork,
                    cornerRadius = 0.dp,
                    showProceduralLabel = false,
                    highResSizePx = 1080,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (scrimVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                        val progress = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
                        val scrimEnter = RecapMotion.HeadingSlideEasing.transform(((progress - 0.04f) / 0.16f).coerceIn(0f, 1f))
                        val scrimExit = RecapMotion.FadeCrossEasing.transform(((progress - 0.42f) / 0.15f).coerceIn(0f, 1f))
                        alpha = scrimEnter * (1f - scrimExit)
                    }
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.56f to Color.Transparent,
                                0.78f to palette.dark.bottomBg.copy(alpha = 0.72f),
                                1.0f to palette.dark.bottomBg.copy(alpha = 0.94f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 52.dp)
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                        val progress = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
                        val scrimEnter = RecapMotion.HeadingSlideEasing.transform(((progress - 0.04f) / 0.16f).coerceIn(0f, 1f))
                        val scrimExit = RecapMotion.FadeCrossEasing.transform(((progress - 0.42f) / 0.15f).coerceIn(0f, 1f))
                        translationY = (1f - scrimEnter) * 26f + scrimExit * 24f
                        alpha = scrimEnter * (1f - scrimExit)
                    },
                contentAlignment = Alignment.Center
            ) {
                GradientDisplayText(
                    text = data.wallCaption,
                    topColor = palette.dark.captionGradientStart,
                    bottomColor = palette.dark.captionGradientEnd,
                    fontSize = 34.sp,
                    minFontSize = 18.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize().fitRecapStage9x16()) {
            if (titleVisible) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .wallLabelPlacement(452f)
                        .padding(horizontal = 24.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                            val progress = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
                            val titleEnter = RecapMotion.HeadingSlideEasing.transform(
                                ((progress - RecapMotion.WALL_TITLE_START_FRAC) / 0.16f).coerceIn(0f, 1f)
                            )
                            translationY = (1f - titleEnter) * 28f
                            alpha = titleEnter
                        }
                ) {
                    SingleLineFitText(
                        text = hero.title,
                        stripTitleTags = true,
                        maxFontSize = 40.sp,
                        minFontSize = 18.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontWeight = FontWeight.Black,
                            fontSize = 40.sp,
                            color = palette.dark.headlineText,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleLineFitText(
                        text = hero.artist,
                        maxFontSize = 22.sp,
                        minFontSize = 12.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexBody,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 22.sp,
                            color = palette.dark.headlineText.copy(alpha = 0.84f),
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    )
                }
            }

            if (playsVisible) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .wallLabelPlacement(580f)
                        .padding(horizontal = 24.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.AlbumWall.startMs).coerceAtLeast(0L)
                            val progress = (localMs.toFloat() / RecapScene.AlbumWall.durationMs.toFloat()).coerceIn(0f, 1f)
                            val playsEnter = RecapMotion.HeadingSlideEasing.transform(
                                ((progress - RecapMotion.WALL_PLAYS_START_FRAC) / 0.16f).coerceIn(0f, 1f)
                            )
                            translationY = (1f - playsEnter) * 22f
                            alpha = playsEnter
                        }
                ) {
                    SingleLineFitText(
                        text = "${hero.playCount}",
                        maxFontSize = 68.sp,
                        minFontSize = 36.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexDisplay,
                            fontWeight = FontWeight.Bold,
                            fontSize = 68.sp,
                            letterSpacing = (-2).sp,
                            color = palette.dark.accent,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleLineFitText(
                        text = "YOUR TOP SONG",
                        maxFontSize = 15.sp,
                        minFontSize = 10.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexLabel,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 1.4.sp,
                            color = palette.dark.headlineText.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Scene 5 (`StatementRippleScene`): Rebuilt high-quality OpenGL/AGSL layered ring pop
 * with large hero stat, centered #1 track artwork inside the rings, bold single-line title,
 * and real-data context line (zero fake duration math).
 */
@Composable
fun StatementRippleScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    isExporting: Boolean = false,
    modifier: Modifier = Modifier
) {
    val abEnd = RecapMotion.S5_RIPPLE_START_MS + RecapMotion.S5_AB_OVERLAP_MS
    val showPartA by remember(timeMs) {
        derivedStateOf { (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L) < abEnd }
    }
    val showRipple by remember(timeMs) {
        derivedStateOf { (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L) >= RecapMotion.S5_RIPPLE_START_MS }
    }

    val sharePct = remember(data.topTrack.playCount, data.totalPlays) {
        ((data.topTrack.playCount.toFloat() * 100f) / data.totalPlays.coerceAtLeast(1).toFloat())
            .roundToInt()
            .coerceIn(1, 100)
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (showPartA) {
            RecapGradientBackdrop(
                topColor = palette.tracks.topBg,
                midColor = palette.tracks.midBg,
                bottomColor = palette.tracks.bottomBg
            )
            TiledGlyphBackdrop(
                glyph = data.shortYear,
                glyphColor = palette.tracks.glyphColor,
                driftProgress = { (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L) / 1000f }
            )
        }

        if (showRipple) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                        alpha = RecapMotion.easedSegment(
                            localMs,
                            RecapMotion.S5_RIPPLE_START_MS,
                            abEnd,
                            RecapMotion.FadeCrossEasing
                        )
                    }
            ) {
                NestedRectRippleShaderBackdrop(
                    phase = {
                        val localMs = (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                        RecapMotion.ringPopPhase((localMs - RecapMotion.S5_RIPPLE_START_MS).coerceAtLeast(0L))
                    },
                    edgeColor = palette.tracks.rippleEdge,
                    coreColor = palette.tracks.rippleCore,
                    baseColor = palette.tracks.midBg,
                    tiltDegrees = RecapMotion.RIPPLE_TILT_DEGREES,
                    preferCanvasFallback = isExporting
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize().fitRecapStage9x16()) {
            if (showPartA) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                            val partAExit = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.S5_RIPPLE_START_MS,
                                abEnd,
                                RecapMotion.FadeCrossEasing
                            )
                            alpha = 1f - partAExit
                            val s = RecapMotion.lerp(1f, 1.12f, partAExit)
                            scaleX = s
                            scaleY = s
                        },
                    contentAlignment = Alignment.Center
                ) {
                    SlideFromRightHeadline(
                        text = data.statementLeadHeadline,
                        color = palette.tracks.headlineText,
                        fontSize = 46.sp,
                        minFontSize = 22.sp,
                        progress = {
                            val localMs = (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                            RecapMotion.segment(localMs, 0L, 900L)
                        }
                    )
                }
            }

            if (showRipple) {
                // Hero artwork centered cleanly inside the layered GL/AGSL rings
                RecapArtworkCard(
                    artwork = data.topTrack.artwork,
                    cornerRadius = 22.dp,
                    showProceduralLabel = false,
                    highResSizePx = 1080,
                    modifier = Modifier
                        .squareBounds(0.5f, 0.49f, RecapMotion.SQUARE_CARD_RIPPLE_FRAC)
                        .graphicsLayer {
                            val t = timeMs()
                            val localMs = (t - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                            val elapsed = (localMs - RecapMotion.S5_RIPPLE_START_MS).coerceAtLeast(0L)
                            val enterP = RecapMotion.easedSegment(
                                elapsed,
                                0L,
                                RecapMotion.S5_CONTENT_ENTER_DUR_MS,
                                RecapMotion.CardShrinkEasing
                            )
                            val breathe = RecapMotion.subtleBreath(elapsed, periodMs = 3_800f, amplitude = 0.016f)
                            val s = RecapMotion.lerp(0.76f, 1.0f, enterP) * breathe
                            scaleX = s
                            scaleY = s
                            alpha = RecapMotion.easedSegment(elapsed, 0L, 280L, RecapMotion.FadeCrossEasing)
                        }
                        .shadow(22.dp, shape = cachedRecapRoundedShape(22f))
                )

                // Large hero stat centered above the rings
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = 128.dp, start = 24.dp, end = 24.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                            val elapsed = (localMs - RecapMotion.S5_RIPPLE_START_MS).coerceAtLeast(0L)
                            val enterP = RecapMotion.easedSegment(
                                elapsed,
                                80L,
                                RecapMotion.S5_CONTENT_ENTER_DUR_MS,
                                RecapMotion.HeadingSlideEasing
                            )
                            translationY = (1f - enterP) * -28f
                            alpha = enterP
                        }
                ) {
                    SingleLineFitText(
                        text = "${data.topTrack.playCount}×",
                        maxFontSize = 80.sp,
                        minFontSize = 40.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexDisplay,
                            fontWeight = FontWeight.Black,
                            fontSize = 80.sp,
                            letterSpacing = (-3).sp,
                            color = palette.tracks.headlineText,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleLineFitText(
                        text = "YOUR #1 MOST REPLAYED",
                        maxFontSize = 15.sp,
                        minFontSize = 10.sp,
                        style = TextStyle(
                            fontFamily = RecapDisplayWideFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            letterSpacing = 1.6.sp,
                            color = palette.tracks.headlineText.copy(alpha = 0.80f),
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Large title headline + real-data context line centered below the rings
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 112.dp, start = 24.dp, end = 24.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                            val elapsed = (localMs - RecapMotion.S5_RIPPLE_START_MS).coerceAtLeast(0L)
                            val enterP = RecapMotion.easedSegment(
                                elapsed,
                                140L,
                                RecapMotion.S5_CONTENT_ENTER_DUR_MS,
                                RecapMotion.HeadingSlideEasing
                            )
                            translationY = (1f - enterP) * 28f
                            alpha = enterP
                        }
                ) {
                    SingleLineFitText(
                        text = data.topTrack.title,
                        stripTitleTags = true,
                        maxFontSize = 40.sp,
                        minFontSize = 20.sp,
                        style = TextStyle(
                            fontFamily = RecapHeadlineFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 40.sp,
                            letterSpacing = (-1.0).sp,
                            color = palette.tracks.headlineText,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val topTrackContext = if (data.topTrack.totalMinutes > 0L) {
                        "${data.topTrack.artist} · ${data.topTrack.totalMinutes} min · $sharePct%"
                    } else {
                        "${data.topTrack.artist} · $sharePct% of ${data.year} plays"
                    }
                    SingleLineFitText(
                        text = topTrackContext,
                        maxFontSize = 19.sp,
                        minFontSize = 11.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexBody,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = palette.tracks.headlineText.copy(alpha = 0.86f),
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Scene 6: Bold single-line supporting stat over giant tiled "26" glyphs.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SupportingStatScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        RecapGradientBackdrop(
            topColor = palette.tracks.topBg,
            midColor = palette.tracks.midBg,
            bottomColor = palette.tracks.bottomBg
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.Cookie12Sided,
            color = Color.White.copy(alpha = 0.24f),
            cxFrac = 0.5f,
            cyFrac = 0.5f,
            radiusFrac = 0.58f,
            rotationDeg = { (timeMs() - RecapScene.SupportingStat.startMs).coerceAtLeast(0L) * 0.015f }
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = palette.tracks.glyphColor,
            driftProgress = { ((timeMs() - RecapScene.SupportingStat.startMs).coerceAtLeast(0L) + 600L) / 1000f }
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .fitRecapStage9x16()
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    val localMs = (timeMs() - RecapScene.SupportingStat.startMs).coerceAtLeast(0L)
                    val enterP = RecapMotion.easedSegment(
                        localMs,
                        0L,
                        RecapMotion.S6_ENTER_DUR_MS,
                        RecapMotion.HeadingSlideEasing
                    )
                    val s = RecapMotion.lerp(1.08f, 1.0f, enterP)
                    scaleX = s
                    scaleY = s
                    alpha = RecapMotion.segment(localMs, 0L, 260L)
                },
            contentAlignment = Alignment.Center
        ) {
            val summaryLine = if (data.uniqueSongCount > 0) {
                "${String.format("%,d", data.totalMinutes)} min · ${data.uniqueSongCount} songs"
            } else {
                data.supportingLine
            }
            SingleLineFitText(
                text = summaryLine,
                maxFontSize = 40.sp,
                minFontSize = 18.sp,
                style = TextStyle(
                    fontFamily = RecapHeadlineFont,
                    fontWeight = FontWeight.Black,
                    fontSize = 40.sp,
                    letterSpacing = (-0.8).sp,
                    color = palette.tracks.headlineText,
                    textAlign = TextAlign.Center
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Scene 7: Two runner-up track/album cards styled with their own extracted artwork palettes,
 * followed by a crisp single-line outro headline.
 */
@Composable
fun TopTrackCardsScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val track1 = data.topTracks.getOrNull(1)
    val track2 = data.topTracks.getOrNull(2)
    val art1 = track1?.artwork ?: data.topAlbums.getOrElse(1) { data.topAlbums.first() }.artwork
    val art2 = track2?.artwork ?: data.topAlbums.getOrElse(2) { data.topAlbums.first() }.artwork

    val half = RecapMotion.S7_OVERLAP_MS / 2L
    val aEnd = RecapMotion.S7_CARD1_END_MS + half
    val bStart = RecapMotion.S7_CARD1_END_MS - half
    val bEnd = RecapMotion.S7_CARD2_END_MS + half
    val cStart = RecapMotion.S7_CARD2_END_MS - half

    val show7A by remember(timeMs) {
        derivedStateOf { (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L) < aEnd }
    }
    val show7B by remember(timeMs) {
        derivedStateOf { (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L) in bStart until bEnd }
    }
    val show7C by remember(timeMs) {
        derivedStateOf { (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L) >= cStart }
    }

    val activePalette = when {
        show7C -> palette.tracks
        show7B && !show7A -> palette.track3
        else -> palette.track2
    }

    Box(modifier = modifier.fillMaxSize()) {
        RecapGradientBackdrop(
            topColor = activePalette.topBg,
            midColor = activePalette.midBg,
            bottomColor = activePalette.bottomBg
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = activePalette.glyphColor,
            driftProgress = { ((timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L) + 1200L) / 1000f }
        )

        Box(modifier = Modifier.fillMaxSize().fitRecapStage9x16()) {
            if (show7A) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                            val outP = RecapMotion.easedSegment(localMs, bStart, aEnd, RecapMotion.HeadingSlideEasing)
                            translationX = -outP * size.width * 0.24f
                            rotationZ = -4f * outP
                            alpha = 1f - RecapMotion.FadeCrossEasing.transform(outP)
                        }
                ) {
                    RecapArtworkCard(
                        artwork = art1,
                        cornerRadius = 22.dp,
                        showProceduralLabel = false,
                        highResSizePx = 1080,
                        modifier = Modifier
                            .squareBounds(0.5f, 0.43f, RecapMotion.SQUARE_CARD_FEATURE_FRAC)
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                                val p = RecapMotion.easedSegment(localMs, 0L, 760L, RecapMotion.CardShrinkEasing)
                                val s = RecapMotion.lerp(1.42f, 1f, p)
                                scaleX = s
                                scaleY = s
                                translationY = (1f - p) * size.height * 0.14f
                            }
                            .shadow(18.dp, shape = cachedRecapRoundedShape(22f))
                    )
                    if (track1 != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 96.dp)
                                .graphicsLayer {
                                    val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                                    alpha = RecapMotion.easedSegment(localMs, 0L, 620L, RecapMotion.CardShrinkEasing)
                                }
                        ) {
                            SingleLineFitText(
                                text = "#2 SONG",
                                maxFontSize = 14.sp,
                                minFontSize = 10.sp,
                                style = TextStyle(
                                    fontFamily = RecapDisplayWideFont,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    letterSpacing = 1.4.sp,
                                    color = palette.track2.headlineText.copy(alpha = 0.72f),
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(4.dp))
                            SingleLineFitText(
                                text = track1.title,
                                stripTitleTags = true,
                                maxFontSize = 34.sp,
                                minFontSize = 18.sp,
                                style = TextStyle(
                                    fontFamily = RecapHeadlineFont,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 34.sp,
                                    color = palette.track2.headlineText,
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            SingleLineFitText(
                                text = track1.artist,
                                maxFontSize = 20.sp,
                                minFontSize = 12.sp,
                                style = TextStyle(
                                    fontFamily = GoogleSansFlexBody,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 20.sp,
                                    color = palette.track2.headlineText.copy(alpha = 0.82f),
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (show7B) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                            val inP = RecapMotion.easedSegment(localMs, bStart, aEnd, RecapMotion.HeadingSlideEasing)
                            val outP = RecapMotion.easedSegment(localMs, cStart, bEnd, RecapMotion.HeadingSlideEasing)
                            translationX = (1f - inP) * size.width * 0.24f - outP * size.width * 0.24f
                            rotationZ = 4f * (1f - inP) - 4f * outP
                            alpha = (inP * 1.4f).coerceIn(0f, 1f) * (1f - RecapMotion.FadeCrossEasing.transform(outP))
                        }
                ) {
                    RecapArtworkCard(
                        artwork = art2,
                        cornerRadius = 22.dp,
                        showProceduralLabel = false,
                        highResSizePx = 1080,
                        modifier = Modifier
                            .squareBounds(0.5f, 0.43f, RecapMotion.SQUARE_CARD_FEATURE_FRAC)
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                                val subMs = (localMs - bStart).coerceAtLeast(0L)
                                val p = RecapMotion.easedSegment(subMs, 0L, 760L, RecapMotion.CardShrinkEasing)
                                val s = RecapMotion.lerp(1.42f, 1f, p)
                                scaleX = s
                                scaleY = s
                                translationY = (1f - p) * size.height * 0.14f
                            }
                            .shadow(18.dp, shape = cachedRecapRoundedShape(22f))
                    )
                    if (track2 != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 96.dp)
                                .graphicsLayer {
                                    val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                                    val subMs = (localMs - bStart).coerceAtLeast(0L)
                                    alpha = RecapMotion.easedSegment(subMs, 0L, 620L, RecapMotion.CardShrinkEasing)
                                }
                        ) {
                            SingleLineFitText(
                                text = "#3 SONG",
                                maxFontSize = 14.sp,
                                minFontSize = 10.sp,
                                style = TextStyle(
                                    fontFamily = RecapDisplayWideFont,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    letterSpacing = 1.4.sp,
                                    color = palette.track3.headlineText.copy(alpha = 0.72f),
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(4.dp))
                            SingleLineFitText(
                                text = track2.title,
                                stripTitleTags = true,
                                maxFontSize = 34.sp,
                                minFontSize = 18.sp,
                                style = TextStyle(
                                    fontFamily = RecapHeadlineFont,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 34.sp,
                                    color = palette.track3.headlineText,
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            SingleLineFitText(
                                text = track2.artist,
                                maxFontSize = 20.sp,
                                minFontSize = 12.sp,
                                style = TextStyle(
                                    fontFamily = GoogleSansFlexBody,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 20.sp,
                                    color = palette.track3.headlineText.copy(alpha = 0.82f),
                                    textAlign = TextAlign.Center
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (show7C) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SlideFromRightHeadline(
                        text = data.cardsOutroHeadline,
                        color = palette.tracks.headlineText,
                        fontSize = 42.sp,
                        minFontSize = 20.sp,
                        progress = {
                            val localMs = (timeMs() - RecapScene.TopTrackCards.startMs).coerceAtLeast(0L)
                            RecapMotion.segment((localMs - cStart).coerceAtLeast(0L), 0L, RecapMotion.S7_OUTRO_ENTER_MS)
                        }
                    )
                }
            }
        }
    }
}
