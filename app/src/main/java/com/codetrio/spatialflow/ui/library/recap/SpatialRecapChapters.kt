package com.codetrio.spatialflow.ui.library.recap

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private val DarkCardSurface = Color(0xFF12141B).copy(alpha = 0.78f)
private val DarkCardBorder = Color.White.copy(alpha = 0.14f)

/**
 * Draw-phase segmented story progress bar (crisp white over Liquid Silk).
 */
@Composable
internal fun RecapProgressBar(
    segmentCount: Int,
    activeIndex: () -> Int,
    activeProgress: () -> Float,
    modifier: Modifier = Modifier
) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = modifier) {
        for (i in 0 until segmentCount.coerceAtLeast(1)) {
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(Color.White.copy(alpha = 0.24f), cornerRadius = r)
                        val active = activeIndex()
                        val fill = when {
                            i < active -> 1f
                            i > active -> 0f
                            else -> activeProgress().coerceIn(0f, 1f)
                        }
                        if (fill > 0.002f) {
                            drawRoundRect(Color.White, size = Size(size.width * fill, size.height), cornerRadius = r)
                        }
                    }
            )
        }
    }
}

@Composable
internal fun RecapPausedPill(alpha: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .graphicsLayer {
                val a = alpha()
                this.alpha = a
                val sc = 0.9f + 0.1f * a
                scaleX = sc
                scaleY = sc
            }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.52f))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = "Paused",
            fontFamily = GoogleSansFlexRecapTitle,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.92f)
        )
    }
}

private fun GraphicsLayerScope.applyMotionBlur(radiusPx: Float) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusPx > 0.5f) {
        renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Decal)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        renderEffect = null
    }
}

private fun formatInt(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(value)

private fun Modifier.dottedCircleOutline(color: Color): Modifier = this.drawWithCache {
    val stroke = Stroke(
        width = 1.8.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
    )
    onDrawBehind {
        drawCircle(color = color, radius = size.minDimension * 0.5f, style = stroke)
    }
}

private fun Modifier.darkCollectorSheenAndTicks(glowColor: Color): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    val tickW = 12.dp.toPx()
    val tickStep = 5.dp.toPx()
    val strokeW = 1.2.dp.toPx()
    val pad = 12.dp.toPx()
    onDrawBehind {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.24f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.42f),
                radius = min(w, h) * 0.72f
            )
        )
        val startY = h * 0.56f
        val endY = h - pad
        var y = startY
        while (y < endY) {
            drawLine(Color.White.copy(alpha = 0.34f), Offset(pad, y), Offset(pad + tickW, y), strokeWidth = strokeW)
            drawLine(Color.White.copy(alpha = 0.34f), Offset(w - pad - tickW, y), Offset(w - pad, y), strokeWidth = strokeW)
            y += tickStep
        }
    }
}

/**
 * Subcomposition-free adaptive single-line text using [TextMeasurer] + [drawWithCache].
 */
@Composable
internal fun SpatialAdaptiveSingleLineText(
    text: String,
    fontFamily: FontFamily,
    fontWeight: FontWeight,
    targetFontSize: TextUnit,
    minFontSize: TextUnit = 12.sp,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    letterSpacing: TextUnit = TextUnit.Unspecified
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseHeightDp = with(density) { (targetFontSize.toPx() * 1.2f).toDp() }

    Spacer(
        modifier = modifier
            .height(baseHeightDp)
            .clipToBounds()
            .drawWithCache {
                val maxWidthPx = size.width.roundToInt().coerceAtLeast(1)
                var chosenSp = targetFontSize.value
                var measured = measurer.measure(
                    text = text,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontSize = chosenSp.sp,
                        letterSpacing = letterSpacing,
                        color = color
                    ),
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
                while (measured.size.width > maxWidthPx && chosenSp > minFontSize.value) {
                    chosenSp = (chosenSp - 1.5f).coerceAtLeast(minFontSize.value)
                    measured = measurer.measure(
                        text = text,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = chosenSp.sp,
                            letterSpacing = letterSpacing,
                            color = color
                        ),
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
                if (measured.size.width > maxWidthPx) {
                    measured = measurer.measure(
                        text = text,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = chosenSp.sp,
                            letterSpacing = letterSpacing,
                            color = color
                        ),
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxWidthPx)
                    )
                }
                val x = when (textAlign) {
                    TextAlign.Start, TextAlign.Left -> 0f
                    TextAlign.End, TextAlign.Right -> (size.width - measured.size.width).coerceAtLeast(0f)
                    else -> ((size.width - measured.size.width) * 0.5f).coerceAtLeast(0f)
                }
                val y = ((size.height - measured.size.height) * 0.5f).coerceAtLeast(0f)
                onDrawBehind {
                    drawText(measured, topLeft = Offset(x, y))
                }
            }
    )
}

@Composable
private fun GiantKineticBackdropWord(
    word: String,
    sway: () -> Float,
    color: Color,
    alpha: () -> Float,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val wordCache = remember(measurer) { GiantWordCache(measurer) }
    val cleanWord = remember(word) { word.uppercase(Locale.ROOT).take(14).ifBlank { "FLOW" } }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val densityObj = Density(density, fontScale)
                val fontPx = 152.dp.toPx()
                onDrawBehind {
                    val a = alpha().coerceIn(0f, 1f)
                    val t = sway()
                    wordCache.drawRow(this, cleanWord, fontPx, densityObj, size.height * 0.16f, t * 32f, color, a)
                    wordCache.drawRow(this, cleanWord, fontPx, densityObj, size.height * 0.50f, -t * 26f + 140f, color, a * 0.65f)
                    wordCache.drawRow(this, cleanWord, fontPx, densityObj, size.height * 0.84f, t * 22f + 260f, color, a * 0.85f)
                }
            }
    )
}

@Composable
internal fun SpatialRecapChapterStage(
    chapter: SpatialRecapChapter,
    recap: PlayerSharedViewModel.ListeningRecap,
    periodLabel: String,
    viewModel: PlayerSharedViewModel,
    slideTheme: RecapSlideTheme,
    progress: () -> Float,
    sway: () -> Float,
    preloadedArt: RecapPreloadedArt? = null,
    isExporting: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp),
            contentAlignment = Alignment.Center
        ) {
            when (chapter) {
                SpatialRecapChapter.LISTENING_TIME -> ListeningTimeFusionChapter(recap, periodLabel, slideTheme, progress, sway)
                SpatialRecapChapter.TOP_ARTIST -> TopArtistFusionChapter(recap, viewModel, slideTheme, progress, sway, preloadedArt)
                SpatialRecapChapter.TOP_ARTISTS_RANKED -> TopArtistsRankedFusionChapter(recap, viewModel, slideTheme, progress, preloadedArt)
                SpatialRecapChapter.TOP_TRACKS_RANKED -> TopTracksRankedFusionChapter(recap, slideTheme, progress, preloadedArt)
                SpatialRecapChapter.SUMMARY_SHEET -> SpatialRecapSummarySheet(
                    recap = recap,
                    periodLabel = periodLabel,
                    viewModel = viewModel,
                    slideTheme = slideTheme,
                    preloadedArt = preloadedArt,
                    isExporting = isExporting
                )
            }
        }
    }
}

/**
 * Chapter 1 (Kinetic Word + Starburst Odometer in Obsidian Glass Frame).
 */
@Composable
private fun ListeningTimeFusionChapter(
    recap: PlayerSharedViewModel.ListeningRecap,
    periodLabel: String,
    slideTheme: RecapSlideTheme,
    progress: () -> Float,
    sway: () -> Float
) {
    val accent = slideTheme.primary
    val onAccent = slideTheme.onPrimary

    Box(modifier = Modifier.fillMaxSize()) {
        GiantKineticBackdropWord(
            word = "${recap.totalMinutes}M",
            sway = sway,
            color = Color.White,
            alpha = { 0.055f * smoothSeg(progress(), 0f, 0.25f) }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = periodLabel.uppercase(Locale.ROOT),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                letterSpacing = 2.sp,
                color = accent,
                modifier = Modifier.graphicsLayer {
                    val p = smoothSeg(progress(), 0f, 0.25f)
                    translationY = (1f - p) * 18f
                    alpha = p
                }
            )

            Spacer(Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = DarkCardSurface,
                border = BorderStroke(1.dp, DarkCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = smoothSeg(progress(), 0.05f, 0.38f)
                        val s = 0.90f + 0.10f * p
                        scaleX = s
                        scaleY = s
                        alpha = p
                        applyMotionBlur((1f - p) * 14f)
                    }
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "You listened for",
                        fontFamily = GoogleSansFlexRecapWide,
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp,
                        color = Color.White
                    )

                    val animMins = (recap.totalMinutes * smoothSeg(progress(), 0.10f, 0.56f))
                        .toLong()
                        .coerceAtLeast(if (recap.totalMinutes > 0L) 1L else 0L)

                    RefStarburstSticker(
                        fillColor = accent,
                        modifier = Modifier
                            .size(224.dp)
                            .graphicsLayer {
                                val p = smoothSeg(progress(), 0.12f, 0.48f)
                                val s = 0.72f + 0.28f * p
                                scaleX = s
                                scaleY = s
                                alpha = p
                            }
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = formatInt(animMins),
                                fontFamily = GoogleSansFlexRecapWide,
                                fontWeight = FontWeight.Black,
                                fontSize = 42.sp,
                                letterSpacing = (-1.5).sp,
                                color = onAccent
                            )
                            Text(
                                text = "minutes",
                                fontFamily = GoogleSansFlexRecapTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = onAccent.copy(alpha = 0.85f)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val p = smoothSeg(progress(), 0.44f, 0.78f)
                                translationY = (1f - p) * 14f
                                alpha = p
                            },
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TelemetryCell("${recap.totalPlayCount}", "PLAYS", accent)
                        TelemetryCell("${recap.listeningStreakDays}D", "STREAK", Color.White)
                        TelemetryCell("${recap.longestSessionMinutes}M", "LONGEST", Color.White)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = "${recap.peakMood}  •  ${recap.peakMoodDescription}",
                fontFamily = GoogleSansFlexRecapTitle,
                fontWeight = FontWeight.Medium,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                color = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.graphicsLayer {
                    val p = smoothSeg(progress(), 0.52f, 0.86f)
                    alpha = p
                }
            )
        }
    }
}

@Composable
private fun TelemetryCell(value: String, label: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontFamily = GoogleSansFlexRecapWide,
            fontWeight = FontWeight.Black,
            fontSize = 20.sp,
            color = valueColor
        )
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
            color = Color.White.copy(alpha = 0.58f)
        )
    }
}

/**
 * Chapter 2: Dark Collector Artist Card (radial glow + dotted circle + barcode ticks + Starburst share).
 */
@Composable
private fun TopArtistFusionChapter(
    recap: PlayerSharedViewModel.ListeningRecap,
    viewModel: PlayerSharedViewModel,
    slideTheme: RecapSlideTheme,
    progress: () -> Float,
    sway: () -> Float,
    preloadedArt: RecapPreloadedArt? = null
) {
    val heroArtist = remember(recap.topArtists) { recap.topArtists.firstOrNull() }
    val artistImage = remember(heroArtist, viewModel.artistProfileMap) {
        viewModel.artistProfileMap[heroArtist?.artist]
            ?: heroArtist?.let { viewModel.getArtistProfileImage(it.artist) ?: it.thumbnailUrl }
            ?: recap.topSongs.firstOrNull { s -> s.artist.equals(heroArtist?.artist, ignoreCase = true) }?.thumbnailUrl
    }
    val sharePct = remember(heroArtist, recap.totalPlayCount) {
        if (heroArtist != null && recap.totalPlayCount > 0) {
            ((heroArtist.count * 100f) / recap.totalPlayCount).roundToInt().coerceIn(1, 100)
        } else 0
    }
    val accent = slideTheme.primary
    val onAccent = slideTheme.onPrimary

    Box(modifier = Modifier.fillMaxSize()) {
        GiantKineticBackdropWord(
            word = heroArtist?.artist ?: "ARTIST",
            sway = sway,
            color = accent,
            alpha = { 0.08f * smoothSeg(progress(), 0f, 0.30f) }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "YOUR #1 ARTIST",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                color = accent,
                modifier = Modifier.graphicsLayer {
                    val p = smoothSeg(progress(), 0f, 0.25f)
                    translationY = (1f - p) * 18f
                    alpha = p
                }
            )

            Spacer(Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = DarkCardSurface,
                border = BorderStroke(1.dp, DarkCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = smoothSeg(progress(), 0.06f, 0.42f)
                        val s = 0.90f + 0.10f * p
                        scaleX = s
                        scaleY = s
                        alpha = p
                        applyMotionBlur((1f - p) * 14f)
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .darkCollectorSheenAndTicks(accent)
                        .padding(horizontal = 24.dp, vertical = 26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        SpatialAdaptiveSingleLineText(
                            text = heroArtist?.artist ?: "—",
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            targetFontSize = 26.sp,
                            minFontSize = 16.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Overlapping portrait + Starburst sticker (zero rotation)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(256.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(214.dp)
                                    .dottedCircleOutline(Color.White.copy(alpha = 0.72f))
                                    .padding(4.dp)
                                    .clip(CircleShape)
                            ) {
                                val preArtist = preloadedArt?.heroArtistBitmap
                                if (preArtist != null) {
                                    Image(
                                        bitmap = preArtist,
                                        contentDescription = heroArtist?.artist,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (!artistImage.isNullOrBlank()) {
                                    SpatialImage(
                                        model = artistImage,
                                        contentDescription = heroArtist?.artist,
                                        size = ImageSemanticSize.ThumbnailLarge,
                                        shape = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Person, null, tint = accent, modifier = Modifier.size(72.dp))
                                    }
                                }
                            }

                            RefStarburstSticker(
                                fillColor = accent,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .size(width = 212.dp, height = 94.dp)
                                    .graphicsLayer {
                                        val p = smoothSeg(progress(), 0.36f, 0.72f)
                                        val s = 0.78f + 0.22f * p
                                        scaleX = s
                                        scaleY = s
                                        alpha = p
                                    }
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (sharePct > 0) "$sharePct% OF PLAYS" else "#1 ARTIST",
                                        fontFamily = GoogleSansFlexRecapWide,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 17.sp,
                                        color = onAccent
                                    )
                                    if (heroArtist != null) {
                                        Text(
                                            text = "${heroArtist.count} plays",
                                            fontFamily = GoogleSansFlexRecapTitle,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                            color = onAccent.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Chapter 3: Dark Collector #1 Artist Card + 2-5 Colored Rank Strips with barcode ticks.
 */
@Composable
private fun TopArtistsRankedFusionChapter(
    recap: PlayerSharedViewModel.ListeningRecap,
    viewModel: PlayerSharedViewModel,
    slideTheme: RecapSlideTheme,
    progress: () -> Float,
    preloadedArt: RecapPreloadedArt? = null
) {
    val topArtists = remember(recap.topArtists) { recap.topArtists.take(5) }
    val hero = topArtists.firstOrNull()
    val heroImg = remember(hero, viewModel.artistProfileMap) {
        viewModel.artistProfileMap[hero?.artist]
            ?: hero?.let { viewModel.getArtistProfileImage(it.artist) ?: it.thumbnailUrl }
            ?: recap.topSongs.firstOrNull { s -> s.artist.equals(hero?.artist, ignoreCase = true) }?.thumbnailUrl
    }
    val accent = slideTheme.primary
    val onAccent = slideTheme.onPrimary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "TOP ARTISTS",
            fontFamily = GoogleSansFlexRecapWide,
            fontWeight = FontWeight.Black,
            fontSize = 24.sp,
            letterSpacing = 1.sp,
            color = Color.White,
            modifier = Modifier.graphicsLayer {
                val p = smoothSeg(progress(), 0f, 0.25f)
                translationY = (1f - p) * 18f
                alpha = p
            }
        )

        Spacer(Modifier.height(14.dp))

        if (hero != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DarkCardSurface,
                border = BorderStroke(1.dp, DarkCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = smoothSeg(progress(), 0.05f, 0.36f)
                        val s = 0.92f + 0.08f * p
                        scaleX = s
                        scaleY = s
                        alpha = p
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .darkCollectorSheenAndTicks(accent)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(52.dp)
                            .background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "1",
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            fontSize = 26.sp,
                            color = onAccent
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(136.dp)
                                .dottedCircleOutline(Color.White.copy(alpha = 0.72f))
                                .padding(3.dp)
                                .clip(CircleShape)
                        ) {
                            val preHeroArtist = preloadedArt?.artistBitmaps?.getOrNull(0) ?: preloadedArt?.heroArtistBitmap
                            if (preHeroArtist != null) {
                                Image(
                                    bitmap = preHeroArtist,
                                    contentDescription = hero.artist,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (!heroImg.isNullOrBlank()) {
                                SpatialImage(
                                    model = heroImg,
                                    contentDescription = hero.artist,
                                    size = ImageSemanticSize.ThumbnailMedium,
                                    shape = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Person, null, tint = accent, modifier = Modifier.size(48.dp))
                                }
                            }
                        }

                        SpatialAdaptiveSingleLineText(
                            text = hero.artist,
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            targetFontSize = 18.sp,
                            minFontSize = 13.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${hero.count} plays",
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.68f)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            topArtists.drop(1).forEachIndexed { idx, artist ->
                val rankColor = RefRankColors.getOrElse(idx) { accent }
                val start = 0.16f + idx * 0.08f
                val img = viewModel.artistProfileMap[artist.artist]
                    ?: viewModel.getArtistProfileImage(artist.artist)
                    ?: artist.thumbnailUrl
                    ?: recap.topSongs.firstOrNull { s -> s.artist.equals(artist.artist, ignoreCase = true) }?.thumbnailUrl

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .graphicsLayer {
                            val p = smoothSeg(progress(), start, start + 0.25f)
                            translationX = (1f - p) * -36f
                            alpha = p
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.size(48.dp)
                    ) {
                        val preRunnerArtist = preloadedArt?.artistBitmaps?.getOrNull(idx + 1)
                        if (preRunnerArtist != null) {
                            Image(
                                bitmap = preRunnerArtist,
                                contentDescription = artist.artist,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (!img.isNullOrBlank()) {
                            SpatialImage(
                                model = img,
                                contentDescription = artist.artist,
                                size = ImageSemanticSize.ThumbnailSmall,
                                shape = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DarkCardSurface,
                        border = BorderStroke(1.dp, DarkCardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 2}",
                                    fontFamily = GoogleSansFlexRecapWide,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 22.sp,
                                    color = rankColor
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp)
                            ) {
                                SpatialAdaptiveSingleLineText(
                                    text = artist.artist,
                                    fontFamily = GoogleSansFlexRecapTitle,
                                    fontWeight = FontWeight.Bold,
                                    targetFontSize = 15.sp,
                                    minFontSize = 12.sp,
                                    color = Color.White,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Spacer(
                                modifier = Modifier
                                    .width(16.dp)
                                    .fillMaxHeight()
                                    .drawWithCache {
                                        val step = 4.dp.toPx()
                                        val stroke = 1.2.dp.toPx()
                                        onDrawBehind {
                                            var y = 6.dp.toPx()
                                            while (y < size.height - 6.dp.toPx()) {
                                                drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width - 4.dp.toPx(), y), stroke)
                                                y += step
                                            }
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Chapter 4: Dark Checkered #1 Song Card + 2-5 Ranked Songs.
 */
@Composable
private fun TopTracksRankedFusionChapter(
    recap: PlayerSharedViewModel.ListeningRecap,
    slideTheme: RecapSlideTheme,
    progress: () -> Float,
    preloadedArt: RecapPreloadedArt? = null
) {
    val topSongs = remember(recap.topSongs) { recap.topSongs.take(5) }
    val hero = topSongs.firstOrNull()
    val accent = slideTheme.primary
    val onAccent = slideTheme.onPrimary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "TOP SONGS",
            fontFamily = GoogleSansFlexRecapWide,
            fontWeight = FontWeight.Black,
            fontSize = 24.sp,
            letterSpacing = 1.sp,
            color = Color.White,
            modifier = Modifier.graphicsLayer {
                val p = smoothSeg(progress(), 0f, 0.25f)
                translationY = (1f - p) * 18f
                alpha = p
            }
        )

        Spacer(Modifier.height(14.dp))

        if (hero != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .graphicsLayer {
                        val p = smoothSeg(progress(), 0.05f, 0.36f)
                        val s = 0.90f + 0.10f * p
                        scaleX = s
                        scaleY = s
                        alpha = p
                    }
            ) {
                Surface(
                    color = Color(0xFF14161E),
                    modifier = Modifier
                        .fillMaxWidth()
                        .refCheckerBorder(
                            colorA = accent.copy(alpha = 0.80f),
                            colorB = slideTheme.primaryContainer,
                            borderWidth = 9.dp
                        )
                        .padding(9.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .background(Color(0xFF14161E))
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            val preHeroSong = preloadedArt?.heroSongBitmap
                            if (preHeroSong != null) {
                                Image(
                                    bitmap = preHeroSong,
                                    contentDescription = hero.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (!hero.thumbnailUrl.isNullOrBlank()) {
                                SpatialImage(
                                    model = hero.thumbnailUrl,
                                    contentDescription = hero.title,
                                    size = ImageSemanticSize.ThumbnailMedium,
                                    shape = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(56.dp))
                                }
                            }
                        }

                        SpatialAdaptiveSingleLineText(
                            text = hero.title,
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            targetFontSize = 16.sp,
                            minFontSize = 12.sp,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SpatialAdaptiveSingleLineText(
                            text = hero.artist,
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontWeight = FontWeight.Medium,
                            targetFontSize = 13.sp,
                            minFontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.68f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${hero.count} plays",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = accent
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = accent,
                    border = BorderStroke(2.dp, Color(0xFF14161E)),
                    modifier = Modifier
                        .size(42.dp)
                        .offset(x = (-12).dp, y = (-12).dp)
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "1",
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp,
                            color = onAccent
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            topSongs.drop(1).forEachIndexed { idx, song ->
                val start = 0.16f + idx * 0.08f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = smoothSeg(progress(), start, start + 0.25f)
                            translationY = (1f - p) * 20f
                            alpha = p
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "${idx + 2}",
                                fontFamily = GoogleSansFlexRecapWide,
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                color = Color.White
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        val preRunnerSong = preloadedArt?.runnerBitmaps?.getOrNull(idx)
                        if (preRunnerSong != null) {
                            Image(
                                bitmap = preRunnerSong,
                                contentDescription = song.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (!song.thumbnailUrl.isNullOrBlank()) {
                            SpatialImage(
                                model = song.thumbnailUrl,
                                contentDescription = song.title,
                                size = ImageSemanticSize.ThumbnailSmall,
                                shape = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clipToBounds()
                    ) {
                        SpatialAdaptiveSingleLineText(
                            text = song.title,
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontWeight = FontWeight.Bold,
                            targetFontSize = 14.5.sp,
                            minFontSize = 12.sp,
                            color = Color.White,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = song.artist,
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }

                    Text(
                        text = "${song.count}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }
}
