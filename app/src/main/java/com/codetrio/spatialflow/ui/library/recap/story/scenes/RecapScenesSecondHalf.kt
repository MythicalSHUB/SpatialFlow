package com.codetrio.spatialflow.ui.library.recap.story.scenes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.ui.library.recap.story.components.GradientDisplayText
import com.codetrio.spatialflow.ui.library.recap.story.components.GradientMarqueeStrip
import com.codetrio.spatialflow.ui.library.recap.story.components.MaterialShapeBgAccent
import com.codetrio.spatialflow.ui.library.recap.story.components.RECAP_TILE_ART_PX
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapArtworkCard
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapWordClock
import com.codetrio.spatialflow.ui.library.recap.story.components.SharedGiantWordBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.components.SingleLineFitText
import com.codetrio.spatialflow.ui.library.recap.story.components.SlideFromRightHeadline
import com.codetrio.spatialflow.ui.library.recap.story.components.StadiumTitleRing
import com.codetrio.spatialflow.ui.library.recap.story.components.TiledGlyphBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.components.cachedRecapRoundedShape
import com.codetrio.spatialflow.ui.library.recap.story.components.dissolveThresholdFor
import com.codetrio.spatialflow.ui.library.recap.story.components.fitRecapStage9x16
import com.codetrio.spatialflow.ui.library.recap.story.components.fitTitleRingStage
import com.codetrio.spatialflow.ui.library.recap.story.components.fractionalBounds
import com.codetrio.spatialflow.ui.library.recap.story.components.squareBounds
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.shaders.RecapGradientBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapDisplayWideFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapHeadlineFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide

/**
 * Scene 8 (`OutlineFramePipScene`): High-resolution centered album art card (~70% screen width)
 * with rounded corners and soft shadow over the drifting "26" tiled backdrop + album-derived gradient.
 * Restores the bold pop-in (`PipExpandEasing`) animation with large single-line title & artist below.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OutlineFramePipScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val showcaseAlbum = data.topAlbums.firstOrNull()
    val albumArt = showcaseAlbum?.artwork ?: data.topTrack.artwork
    val albumTitle = showcaseAlbum?.title ?: data.topTrack.title
    val albumArtist = showcaseAlbum?.artist ?: data.topTrack.artist
    val p = palette.albumShowcase

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        RecapGradientBackdrop(
            topColor = p.topBg,
            midColor = p.midBg,
            bottomColor = p.bottomBg,
            midStop = 0.48f
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.Cookie9Sided,
            color = p.accent.copy(alpha = 0.08f),
            cxFrac = 0.5f,
            cyFrac = 0.44f,
            radiusFrac = 0.62f,
            rotationDeg = { (timeMs() - RecapScene.OutlineFramePip.startMs).coerceAtLeast(0L) * 0.015f }
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = p.glyphColor,
            driftProgress = { ((timeMs() - RecapScene.OutlineFramePip.startMs).coerceAtLeast(0L) + 400L) / 1000f }
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val glowRadius = size.width * 0.70f
                    val glowCenter = Offset(size.width * 0.5f, size.height * RecapMotion.OUTLINE_CARD_CENTER_Y_FRAC)
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(p.accent.copy(alpha = 0.24f), Color.Transparent),
                        center = glowCenter,
                        radius = glowRadius
                    )
                    onDrawBehind {
                        drawCircle(brush = glowBrush, radius = glowRadius, center = glowCenter)
                    }
                }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .fitRecapStage9x16()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            RecapArtworkCard(
                artwork = albumArt,
                cornerRadius = 24.dp,
                showProceduralLabel = false,
                highResSizePx = 1280,
                modifier = Modifier
                    .fillMaxWidth(RecapMotion.SQUARE_CARD_OUTLINE_FRAC / 0.90f)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        val t = timeMs()
                        val localMs = (t - RecapScene.OutlineFramePip.startMs).coerceAtLeast(0L)
                        val enterP = RecapMotion.easedSegment(
                            localMs,
                            0L,
                            RecapMotion.S8_CARD_ENTER_MS + 180L,
                            RecapMotion.PipExpandEasing
                        )
                        val breathe = RecapMotion.subtleBreath(localMs, periodMs = 4_200f, amplitude = 0.015f)
                        val s = RecapMotion.lerp(0.42f, 1.0f, enterP) * breathe
                        scaleX = s
                        scaleY = s
                        translationY = (1f - enterP) * 42f
                        alpha = RecapMotion.easedSegment(localMs, 0L, 260L, RecapMotion.FadeCrossEasing)
                    }
                    .shadow(
                        elevation = 28.dp,
                        shape = cachedRecapRoundedShape(24f),
                        ambientColor = Color.Black.copy(alpha = 0.55f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
            )

            Spacer(Modifier.height(26.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.OutlineFramePip.startMs).coerceAtLeast(0L)
                        val enterP = RecapMotion.easedSegment(
                            localMs,
                            RecapMotion.S8_TEXT_ENTER_START_MS,
                            RecapMotion.S8_TEXT_ENTER_START_MS + RecapMotion.S8_TEXT_ENTER_DUR_MS,
                            RecapMotion.HeadingSlideEasing
                        )
                        translationX = (1f - enterP) * size.width * 0.28f
                        alpha = enterP
                    }
            ) {
                SingleLineFitText(
                    text = "TOP ALBUM",
                    maxFontSize = 14.sp,
                    minFontSize = 10.sp,
                    style = TextStyle(
                        fontFamily = RecapDisplayWideFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 14.sp,
                        letterSpacing = 1.6.sp,
                        color = p.accent,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                SingleLineFitText(
                    text = albumTitle,
                    stripTitleTags = true,
                    maxFontSize = 40.sp,
                    minFontSize = 20.sp,
                    style = TextStyle(
                        fontFamily = RecapHeadlineFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 40.sp,
                        letterSpacing = (-1.0).sp,
                        color = p.headlineText,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                SingleLineFitText(
                    text = albumArtist,
                    maxFontSize = 24.sp,
                    minFontSize = 14.sp,
                    style = TextStyle(
                        fontFamily = GoogleSansFlexBody,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 24.sp,
                        color = p.headlineText.copy(alpha = 0.86f),
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Scene 9: Dynamic #2 artist palette gradient with oversized glyphs and sliding headline.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CrewIntroScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        RecapGradientBackdrop(
            topColor = palette.crew.topBg,
            midColor = palette.crew.midBg,
            bottomColor = palette.crew.bottomBg
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.SoftBurst,
            color = palette.crew.accent.copy(alpha = 0.14f),
            cxFrac = 0.5f,
            cyFrac = 0.5f,
            radiusFrac = 0.52f,
            rotationDeg = { (timeMs() - RecapScene.CrewIntro.startMs).coerceAtLeast(0L) * 0.02f }
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = palette.crew.glyphColor,
            driftProgress = { (timeMs() - RecapScene.CrewIntro.startMs).coerceAtLeast(0L) / 1000f }
        )
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            SlideFromRightHeadline(
                text = data.crewIntroHeadline,
                color = palette.crew.headlineText,
                fontSize = 42.sp,
                minFontSize = 20.sp,
                progress = {
                    val localMs = (timeMs() - RecapScene.CrewIntro.startMs).coerceAtLeast(0L)
                    RecapMotion.segment(localMs, 0L, RecapMotion.S9_HEADLINE_ENTER_MS)
                }
            )
        }
    }
}

/**
 * Scene 10 (`ArtistMarqueeCrewScene`): Single large portrait/artwork for #2 artist (no collage),
 * drifting "26" tiled backdrop, kinetic scrolling marquee energy, and crisp #2 artist text below.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistMarqueeCrewScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val artist = data.secondArtist
    val p = palette.crew

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        RecapGradientBackdrop(
            topColor = p.topBg,
            midColor = p.midBg,
            bottomColor = p.bottomBg,
            midStop = 0.50f
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.SoftBurst,
            color = p.accent.copy(alpha = 0.09f),
            cxFrac = 0.5f,
            cyFrac = 0.42f,
            radiusFrac = 0.62f,
            rotationDeg = { (timeMs() - RecapScene.ArtistMarqueeCrew.startMs).coerceAtLeast(0L) * 0.02f }
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = p.glyphColor,
            driftProgress = { ((timeMs() - RecapScene.ArtistMarqueeCrew.startMs).coerceAtLeast(0L) + 800L) / 1000f }
        )
        GradientMarqueeStrip(
            text = "#2 · ${artist.name.uppercase()}",
            topColor = p.captionGradientStart.copy(alpha = 0.16f),
            bottomColor = p.accent.copy(alpha = 0.16f),
            fontSize = 54.sp,
            scrollDirection = -1f,
            speedPxPerSec = 185f,
            elapsedSeconds = { (timeMs() - RecapScene.ArtistMarqueeCrew.startMs).coerceAtLeast(0L) / 1000f },
            modifier = Modifier.fractionalBounds(0.5f, 0.19f, 1.0f, 0.09f)
        )
        GradientMarqueeStrip(
            text = "${artist.playCount} PLAYS",
            topColor = p.captionGradientStart.copy(alpha = 0.16f),
            bottomColor = p.accent.copy(alpha = 0.16f),
            fontSize = 54.sp,
            scrollDirection = 1f,
            speedPxPerSec = 195f,
            elapsedSeconds = { (timeMs() - RecapScene.ArtistMarqueeCrew.startMs).coerceAtLeast(0L) / 1000f },
            modifier = Modifier.fractionalBounds(0.5f, 0.89f, 1.0f, 0.09f)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .fitRecapStage9x16()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            RecapArtworkCard(
                artwork = artist.artwork,
                cornerRadius = 26.dp,
                showProceduralLabel = false,
                highResSizePx = 1080,
                modifier = Modifier
                    .fillMaxWidth(RecapMotion.SQUARE_CARD_ARTIST_FRAC / 0.90f)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.ArtistMarqueeCrew.startMs).coerceAtLeast(0L)
                        val enterP = RecapMotion.easedSegment(
                            localMs,
                            0L,
                            RecapMotion.S10_CARD_ENTER_MS,
                            RecapMotion.HeadingSlideEasing
                        )
                        val s = RecapMotion.lerp(1.26f, 1.0f, enterP) +
                            0.020f * RecapMotion.subtleCos(localMs, 4_200f)
                        scaleX = s
                        scaleY = s
                        translationX = -(1f - enterP) * 56f
                        translationY = RecapMotion.subtleCos(localMs + 420L, 4_600f) * 8f
                        alpha = RecapMotion.lerp(0.35f, 1.0f, enterP)
                    }
                    .shadow(
                        elevation = 24.dp,
                        shape = cachedRecapRoundedShape(26f),
                        ambientColor = Color.Black.copy(alpha = 0.50f),
                        spotColor = Color.Black.copy(alpha = 0.60f)
                    )
            )

            Spacer(Modifier.height(24.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.ArtistMarqueeCrew.startMs).coerceAtLeast(0L)
                        val enterP = RecapMotion.easedSegment(
                            localMs,
                            RecapMotion.S10_TEXT_START_MS,
                            RecapMotion.S10_TEXT_START_MS + RecapMotion.S10_TEXT_DUR_MS,
                            RecapMotion.WhiteBandRevealEasing
                        )
                        translationY = (1f - enterP) * 38f
                        alpha = enterP
                    }
            ) {
                SingleLineFitText(
                    text = data.crewCaption,
                    maxFontSize = 18.sp,
                    minFontSize = 12.sp,
                    style = TextStyle(
                        fontFamily = GoogleSansFlexBody,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = p.headlineText.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                SingleLineFitText(
                    text = artist.name,
                    maxFontSize = 44.sp,
                    minFontSize = 20.sp,
                    style = TextStyle(
                        fontFamily = RecapHeadlineFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 44.sp,
                        letterSpacing = (-1.0).sp,
                        color = p.headlineText,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                val artistRankText = if (artist.totalMinutes > 0L) {
                    "#2 ARTIST · ${artist.playCount} plays · ${artist.totalMinutes} min"
                } else {
                    "#2 ARTIST · ${artist.playCount} plays"
                }
                SingleLineFitText(
                    text = artistRankText,
                    maxFontSize = 17.sp,
                    minFontSize = 11.sp,
                    style = TextStyle(
                        fontFamily = RecapDisplayWideFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        letterSpacing = 1.0.sp,
                        color = p.headlineText.copy(alpha = 0.90f),
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Scene 11 (`ArtistLegendMarqueeScene` — Top Artist slide):
 * Matches Scene 10 with drifting "26" tiled backdrop, kinetic marquee strips,
 * punchy zoom/slide entrance, single large portrait, caption, name, and stats.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistLegendMarqueeScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val artist = data.topArtist
    val p = palette.topArtist

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        RecapGradientBackdrop(
            topColor = p.topBg,
            midColor = p.midBg,
            bottomColor = p.bottomBg,
            midStop = 0.50f
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.Cookie12Sided,
            color = p.accent.copy(alpha = 0.09f),
            cxFrac = 0.5f,
            cyFrac = 0.44f,
            radiusFrac = 0.64f,
            rotationDeg = { -(timeMs() - RecapScene.ArtistLegendMarquee.startMs).coerceAtLeast(0L) * 0.018f }
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = p.glyphColor,
            driftProgress = { ((timeMs() - RecapScene.ArtistLegendMarquee.startMs).coerceAtLeast(0L) + 1200L) / 1000f }
        )
        GradientMarqueeStrip(
            text = "#1 · ${artist.name.uppercase()}",
            topColor = p.captionGradientStart.copy(alpha = 0.16f),
            bottomColor = p.accent.copy(alpha = 0.16f),
            fontSize = 54.sp,
            scrollDirection = -1f,
            speedPxPerSec = 185f,
            elapsedSeconds = { (timeMs() - RecapScene.ArtistLegendMarquee.startMs).coerceAtLeast(0L) / 1000f },
            modifier = Modifier.fractionalBounds(0.5f, 0.19f, 1.0f, 0.09f)
        )
        GradientMarqueeStrip(
            text = "${artist.playCount} PLAYS",
            topColor = p.captionGradientStart.copy(alpha = 0.16f),
            bottomColor = p.accent.copy(alpha = 0.16f),
            fontSize = 54.sp,
            scrollDirection = 1f,
            speedPxPerSec = 195f,
            elapsedSeconds = { (timeMs() - RecapScene.ArtistLegendMarquee.startMs).coerceAtLeast(0L) / 1000f },
            modifier = Modifier.fractionalBounds(0.5f, 0.89f, 1.0f, 0.09f)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .fitRecapStage9x16()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            RecapArtworkCard(
                artwork = artist.artwork,
                cornerRadius = 28.dp,
                showProceduralLabel = false,
                highResSizePx = 1080,
                modifier = Modifier
                    .fillMaxWidth(RecapMotion.SQUARE_CARD_TOP_ARTIST_FRAC / 0.90f)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.ArtistLegendMarquee.startMs).coerceAtLeast(0L)
                        val enterP = RecapMotion.easedSegment(
                            localMs,
                            0L,
                            RecapMotion.S11_CARD_ENTER_MS,
                            RecapMotion.HeadingSlideEasing
                        )
                        val s = RecapMotion.lerp(1.26f, 1.0f, enterP) +
                            0.018f * RecapMotion.subtleCos(localMs, 4_600f)
                        scaleX = s
                        scaleY = s
                        translationX = (1f - enterP) * 52f
                        alpha = RecapMotion.lerp(0.45f, 1.0f, enterP)
                    }
                    .shadow(
                        elevation = 28.dp,
                        shape = cachedRecapRoundedShape(28f),
                        ambientColor = Color.Black.copy(alpha = 0.55f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
            )

            Spacer(Modifier.height(24.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val localMs = (timeMs() - RecapScene.ArtistLegendMarquee.startMs).coerceAtLeast(0L)
                        val enterP = RecapMotion.easedSegment(
                            localMs,
                            RecapMotion.S11_TEXT_START_MS,
                            RecapMotion.S11_TEXT_START_MS + RecapMotion.S11_TEXT_DUR_MS,
                            RecapMotion.WhiteBandRevealEasing
                        )
                        translationY = (1f - enterP) * 36f
                        alpha = enterP
                    }
            ) {
                SingleLineFitText(
                    text = data.legendCaption,
                    maxFontSize = 18.sp,
                    minFontSize = 12.sp,
                    style = TextStyle(
                        fontFamily = GoogleSansFlexBody,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = p.headlineText.copy(alpha = 0.82f),
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                SingleLineFitText(
                    text = artist.name,
                    maxFontSize = 48.sp,
                    minFontSize = 22.sp,
                    style = TextStyle(
                        fontFamily = RecapHeadlineFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 48.sp,
                        letterSpacing = (-1.2).sp,
                        color = p.headlineText,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                val artistRankText = if (artist.totalMinutes > 0L) {
                    "#1 ARTIST · ${artist.playCount} plays · ${artist.totalMinutes} min"
                } else {
                    "#1 ARTIST · ${artist.playCount} plays"
                }
                SingleLineFitText(
                    text = artistRankText,
                    maxFontSize = 17.sp,
                    minFontSize = 11.sp,
                    style = TextStyle(
                        fontFamily = RecapDisplayWideFont,
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        letterSpacing = 1.0.sp,
                        color = p.headlineText.copy(alpha = 0.90f),
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

internal data class HeartTileCoord(val cx: Float, val cy: Float, val sizeFrac: Float = 0.175f)

internal val HeartClusterTiles = listOf(
    HeartTileCoord(0.50f, 0.345f),
    HeartTileCoord(0.34f, 0.275f),
    HeartTileCoord(0.66f, 0.275f),
    HeartTileCoord(0.19f, 0.355f),
    HeartTileCoord(0.81f, 0.355f),
    HeartTileCoord(0.21f, 0.475f),
    HeartTileCoord(0.79f, 0.475f),
    HeartTileCoord(0.30f, 0.585f),
    HeartTileCoord(0.70f, 0.585f),
    HeartTileCoord(0.40f, 0.675f),
    HeartTileCoord(0.60f, 0.675f),
    HeartTileCoord(0.50f, 0.755f)
)

/**
 * Scene 12: Dynamic gradient + 12-tile symmetrical Heart shape dissolving into the #1 hero card.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlobClusterDissolveScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val pool = data.galleryPool
    val tiles = remember { HeartClusterTiles }

    val showHero by remember(timeMs) {
        derivedStateOf {
            (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L) >= RecapMotion.S12_HERO_START_MS
        }
    }
    val showText by remember(timeMs) {
        derivedStateOf {
            (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L) < RecapMotion.S12_TEXT_FADE_END_MS
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        RecapGradientBackdrop(
            topColor = palette.cluster.topBg,
            midColor = palette.cluster.midBg,
            bottomColor = palette.cluster.bottomBg
        )
        TiledGlyphBackdrop(
            glyph = data.shortYear,
            glyphColor = palette.cluster.glyphColor,
            scaleMultiplier = 1.05f,
            driftProgress = { (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L) / 1000f }
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.Clover4Leaf,
            color = Color.White.copy(alpha = 0.22f),
            cxFrac = 0.86f,
            cyFrac = 0.14f,
            radiusFrac = 0.22f,
            rotationDeg = { (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L) * 0.018f }
        )
        MaterialShapeBgAccent(
            polygon = MaterialShapes.PuffyDiamond,
            color = Color.White.copy(alpha = 0.22f),
            cxFrac = 0.14f,
            cyFrac = 0.86f,
            radiusFrac = 0.24f,
            rotationDeg = { -(timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L) * 0.016f }
        )

        Box(modifier = Modifier.fillMaxSize().fitRecapStage9x16()) {
            tiles.forEachIndexed { idx, tile ->
                val threshold = remember(idx, tiles.size) { dissolveThresholdFor(idx, tiles.size) }
                val tileAlive by remember(timeMs, threshold) {
                    derivedStateOf {
                        val localMs = (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L)
                        val dissolveP = RecapMotion.segment(localMs, RecapMotion.S12_DISSOLVE_START_MS, RecapMotion.S12_DISSOLVE_END_MS)
                        dissolveP < threshold + 0.14f
                    }
                }
                if (tileAlive) {
                    RecapArtworkCard(
                        artwork = pool[(idx + 1) % pool.size],
                        cornerRadius = 12.dp,
                        showProceduralLabel = false,
                        decodeSizePx = RECAP_TILE_ART_PX,
                        modifier = Modifier
                            .squareBounds(tile.cx, tile.cy, tile.sizeFrac)
                            .graphicsLayer {
                                val localMs = (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L)
                                val enterP = RecapMotion.easedSegment(
                                    localMs,
                                    idx * 45L,
                                    idx * 45L + 380L,
                                    RecapMotion.HeadingSlideEasing
                                )
                                val dissolveP = RecapMotion.segment(localMs, RecapMotion.S12_DISSOLVE_START_MS, RecapMotion.S12_DISSOLVE_END_MS)
                                val vis = when {
                                    dissolveP <= 0f -> 1f
                                    dissolveP >= threshold + 0.14f -> 0f
                                    dissolveP >= threshold -> 1f - ((dissolveP - threshold) / 0.14f)
                                    else -> 1f
                                }
                                alpha = (enterP * vis).coerceIn(0f, 1f)
                                val sc = RecapMotion.lerp(0.76f, 1.0f, enterP) * RecapMotion.lerp(0.84f, 1.0f, vis)
                                scaleX = sc
                                scaleY = sc
                            }
                    )
                }
            }

            if (showText) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 36.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L)
                            alpha = 1f - RecapMotion.segment(
                                localMs,
                                RecapMotion.S12_TEXT_FADE_START_MS,
                                RecapMotion.S12_TEXT_FADE_END_MS
                            )
                        }
                ) {
                    GradientDisplayText(
                        text = "YOUR",
                        topColor = Color.White,
                        bottomColor = palette.cluster.captionGradientEnd,
                        fontSize = 44.sp,
                        minFontSize = 24.sp,
                        useWideFont = true,
                        alpha = 0.96f,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(2.dp))
                    GradientDisplayText(
                        text = "${data.year}",
                        topColor = Color.White,
                        bottomColor = palette.cluster.captionGradientEnd,
                        fontSize = 52.sp,
                        minFontSize = 28.sp,
                        useWideFont = true,
                        alpha = 0.96f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (showHero) {
            Box(modifier = Modifier.fillMaxSize().fitTitleRingStage()) {
                Box(
                    modifier = Modifier
                        .squareBounds(
                            cxFrac = 0.5f,
                            cyFrac = RecapMotion.FINAL_CARD_CENTER_Y_FRAC,
                            sizeFrac = RecapMotion.SQUARE_CARD_FINAL_FRAC
                        )
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.BlobClusterDissolve.startMs).coerceAtLeast(0L)
                            val heroAppear = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.S12_HERO_START_MS,
                                RecapMotion.S12_HERO_END_MS,
                                RecapMotion.CardShrinkEasing
                            )
                            alpha = heroAppear
                            shape = cachedRecapRoundedShape(RecapMotion.CARD_CORNER_RADIUS_DP * heroAppear)
                            clip = heroAppear > 0.04f
                        }
                ) {
                    RecapArtworkCard(
                        artwork = data.topTrack.artwork,
                        cornerRadius = 0.dp,
                        showProceduralLabel = false,
                        highResSizePx = 1080,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/**
 * Scene 13: Final Share Card tinted by #1 track artwork colors.
 */
@Composable
fun FinalShareCardScene(
    data: ListeningRecapData,
    palette: RecapPalette,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        RecapGradientBackdrop(
            topColor = palette.finalScene.topBg,
            midColor = palette.finalScene.midBg,
            bottomColor = palette.finalScene.bottomBg
        )

        SharedGiantWordBackdrop(
            word = "SPATIALFLOW",
            seconds = { RecapWordClock.secondsNow() },
            color = {
                val localMs = (timeMs() - RecapScene.FinalShareCard.startMs).coerceAtLeast(0L)
                val bgWordAlpha = RecapMotion.easedSegment(localMs, 180L, 950L, RecapMotion.FadeCrossEasing)
                palette.finalScene.ringInk.copy(alpha = 0.085f * bgWordAlpha)
            },
            rotationDeg = { 0f },
            centerXFrac = { 0.50f },
            centerYFrac = { 0.50f },
            rowHalfCount = 4,
            rowFill = { 1f },
            fontFamily = GoogleSansFlexRecapWide,
            fontSizeDp = 154f,
            speedDpPerSec = 26f
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val localMs = (timeMs() - RecapScene.FinalShareCard.startMs).coerceAtLeast(0L)
                    val enterP = RecapMotion.easedSegment(
                        localMs,
                        RecapMotion.S13_CONVERGE_START_MS,
                        RecapMotion.S13_CONVERGE_START_MS + 460L,
                        RecapMotion.FadeCrossEasing
                    )
                    val s = RecapMotion.lerp(1.08f, 1.0f, enterP)
                    scaleX = s
                    scaleY = s
                    alpha = enterP
                }
        ) {
            StadiumTitleRing(
                yearPrefix = data.yearPrefix,
                yearSuffix = data.shortYear,
                sideWord = "RECAP",
                inkColor = palette.finalScene.ringInk,
                cutoutColor = palette.finalScene.bottomBg,
                cardWidthFrac = RecapMotion.SQUARE_CARD_FINAL_FRAC,
                cardHeightFrac = RecapMotion.FINAL_CARD_HEIGHT_FRAC,
                isSquareCard = true,
                ringWidthFrac = RecapMotion.FINAL_RING_WIDTH_FRAC,
                ringHeightFrac = RecapMotion.FINAL_RING_HEIGHT_FRAC,
                centerYFrac = RecapMotion.FINAL_CARD_CENTER_Y_FRAC,
                showPinwheel = false
            )
        }

        Box(modifier = Modifier.fillMaxSize().fitTitleRingStage()) {
            Box(
                modifier = Modifier.squareBounds(
                    cxFrac = 0.5f,
                    cyFrac = RecapMotion.FINAL_CARD_CENTER_Y_FRAC,
                    sizeFrac = RecapMotion.SQUARE_CARD_FINAL_FRAC
                )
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
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.FinalShareCard.startMs).coerceAtLeast(0L)
                            alpha = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.S13_TEXT_FADE_START_MS,
                                RecapMotion.S13_TEXT_FADE_START_MS + RecapMotion.S13_TEXT_FADE_DUR_MS,
                                RecapMotion.FadeCrossEasing
                            )
                        }
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.10f),
                                    0.52f to Color.Transparent,
                                    0.78f to Color.Black.copy(alpha = 0.56f),
                                    1.0f to Color.Black.copy(alpha = 0.84f)
                                )
                            )
                        )
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .graphicsLayer {
                            val localMs = (timeMs() - RecapScene.FinalShareCard.startMs).coerceAtLeast(0L)
                            alpha = RecapMotion.easedSegment(
                                localMs,
                                RecapMotion.S13_TEXT_FADE_START_MS,
                                RecapMotion.S13_TEXT_FADE_START_MS + RecapMotion.S13_TEXT_FADE_DUR_MS,
                                RecapMotion.FadeCrossEasing
                            )
                        }
                ) {
                    SingleLineFitText(
                        text = data.topTrack.title,
                        stripTitleTags = true,
                        maxFontSize = 18.sp,
                        minFontSize = 10.sp,
                        style = TextStyle(
                            fontFamily = RecapHeadlineFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleLineFitText(
                        text = data.topArtist.name.uppercase(),
                        maxFontSize = 12.sp,
                        minFontSize = 8.sp,
                        style = TextStyle(
                            fontFamily = RecapDisplayWideFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp,
                            letterSpacing = 0.8.sp,
                            color = palette.finalScene.innerCardText,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
