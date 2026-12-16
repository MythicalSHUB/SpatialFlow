package com.codetrio.spatialflow.ui.library.recap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import java.text.NumberFormat
import java.util.Locale

internal enum class RecapPassStyle {
    OBSIDIAN,
    PAPER
}

/**
 * SpatialFlow Obsidian 2-Column Collectible Summary Sheet (dark-luxe palette + 2-column layout).
 * Used both on the final story chapter and for 1080x1920 Compose PNG export.
 */
@Composable
internal fun SpatialRecapSummarySheet(
    recap: PlayerSharedViewModel.ListeningRecap,
    periodLabel: String,
    viewModel: PlayerSharedViewModel,
    slideTheme: RecapSlideTheme,
    preloadedArt: RecapPreloadedArt?,
    isExporting: Boolean,
    modifier: Modifier = Modifier
) {
    val topSongs = remember(recap.topSongs) { recap.topSongs.take(5) }
    val topArtists = remember(recap.topArtists) { recap.topArtists.take(5) }
    val heroSong = topSongs.firstOrNull()
    val heroArtist = topArtists.firstOrNull()
    val heroArtistImg = remember(heroArtist, viewModel.artistProfileMap) {
        viewModel.artistProfileMap[heroArtist?.artist]
            ?: heroArtist?.let { viewModel.getArtistProfileImage(it.artist) ?: it.thumbnailUrl }
            ?: recap.topSongs.firstOrNull { s -> s.artist.equals(heroArtist?.artist, ignoreCase = true) }?.thumbnailUrl
    }
    val formattedMinutes = remember(recap.totalMinutes) {
        NumberFormat.getIntegerInstance(Locale.getDefault()).format(recap.totalMinutes)
    }

    val accent = slideTheme.primary
    val onAccent = slideTheme.onPrimary
    val sheetBg = Color(0xFF12141B).copy(alpha = 0.90f)
    val starburstShape = remember { StarburstShape(points = 11, innerRatio = 0.70f) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = sheetBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (!isExporting) Modifier.verticalScroll(rememberScrollState()) else Modifier)
        ) {
            // Tinted header strip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(accent.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    .padding(top = 18.dp, bottom = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = periodLabel.uppercase(Locale.ROOT),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp,
                        color = accent
                    )
                    Surface(shape = RoundedCornerShape(50), color = accent) {
                        Text(
                            text = "SPATIALFLOW RECAP",
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp,
                            color = onAccent,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 2-Column Top Songs & Top Artists
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // LEFT: TOP SONGS
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        val pre = preloadedArt?.heroSongBitmap
                        val thumb = heroSong?.thumbnailUrl
                        if (pre != null) {
                            Image(pre, heroSong?.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else if (!thumb.isNullOrBlank()) {
                            SpatialImage(
                                model = thumb,
                                contentDescription = heroSong.title,
                                size = ImageSemanticSize.ThumbnailMedium,
                                shape = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(38.dp))
                            }
                        }
                    }

                    Text(
                        text = "TOP SONGS",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 1.2.sp,
                        color = accent
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        topSongs.forEachIndexed { idx, song ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    color = if (idx == 0) accent else Color.White.copy(alpha = 0.50f)
                                )
                                Text(
                                    text = song.title,
                                    fontFamily = GoogleSansFlexRecapTitle,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // RIGHT: TOP ARTISTS
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        val pre = preloadedArt?.heroArtistBitmap
                        if (pre != null) {
                            Image(pre, heroArtist?.artist, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else if (!heroArtistImg.isNullOrBlank()) {
                            SpatialImage(
                                model = heroArtistImg,
                                contentDescription = heroArtist?.artist,
                                size = ImageSemanticSize.ThumbnailMedium,
                                shape = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Person, null, tint = accent, modifier = Modifier.size(38.dp))
                            }
                        }
                    }

                    Text(
                        text = "TOP ARTISTS",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 1.2.sp,
                        color = accent
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        topArtists.forEachIndexed { idx, artist ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp,
                                    color = if (idx == 0) accent else Color.White.copy(alpha = 0.50f)
                                )
                                Text(
                                    text = artist.artist,
                                    fontFamily = GoogleSansFlexRecapTitle,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                color = Color.White.copy(alpha = 0.10f)
            )
            Spacer(Modifier.height(12.dp))

            // Bottom Split: Personality Vibe + Dashed Starburst Listening Time
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "LISTENER VIBE",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.2.sp,
                        color = accent
                    )
                    Text(
                        text = recap.personality.title.uppercase(Locale.ROOT),
                        fontFamily = GoogleSansFlexRecapWide,
                        fontWeight = FontWeight.Black,
                        fontSize = 14.sp,
                        color = Color.White
                    )
                    Text(
                        text = recap.peakMoodDescription,
                        fontFamily = GoogleSansFlexRecapTitle,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(width = 152.dp, height = 114.dp)
                        .drawWithCache {
                            val outline = starburstShape.createOutline(size, layoutDirection, this)
                            val path = (outline as Outline.Generic).path
                            val stroke = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                            )
                            onDrawBehind {
                                drawPath(path = path, color = accent.copy(alpha = 0.14f))
                                drawPath(path = path, color = accent, style = stroke)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formattedMinutes,
                            fontFamily = GoogleSansFlexRecapWide,
                            fontWeight = FontWeight.Black,
                            fontSize = 22.sp,
                            letterSpacing = (-0.8).sp,
                            color = Color.White
                        )
                        Text(
                            text = "minutes",
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "SpatialFlow Music",
                        fontFamily = GoogleSansFlexRecapTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
                Text(
                    text = "${recap.totalPlayCount} plays",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.56f)
                )
            }
        }
    }
}
