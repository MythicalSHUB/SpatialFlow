package com.codetrio.spatialflow.ui.library.recap

import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.player.share.export.VideoFrameRenderer
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RecapPreloadedArt(
    val heroSongBitmap: ImageBitmap? = null,
    val heroArtistBitmap: ImageBitmap? = null,
    val runnerBitmaps: List<ImageBitmap?> = emptyList(),
    val artistBitmaps: List<ImageBitmap?> = emptyList(),
    val collageBitmaps: List<ImageBitmap> = emptyList()
)

/**
 * Compose-native Image exporter for any SpatialFlow Recap chapter.
 * Renders [SpatialLiquidSilkBackdrop], [recapDotGrid], and [SpatialRecapChapterStage]
 * offscreen via [VideoFrameRenderer] at 1080x1920 for 1:1 visual parity.
 */
object RecapExporter {

    private const val EXPORT_WIDTH = 1080
    private const val EXPORT_HEIGHT = 1920
    private const val REFERENCE_DENSITY = 3f // 1080 / 3 = 360dp width

    suspend fun preloadRecapArt(
        context: Context,
        recap: PlayerSharedViewModel.ListeningRecap,
        viewModel: PlayerSharedViewModel?
    ): RecapPreloadedArt = withContext(Dispatchers.IO) {
        val topSongs = recap.topSongs.take(5)
        val topArtists = recap.topArtists.take(5)

        val songBmps = topSongs.mapIndexed { idx, song ->
            loadBitmap(context, song.thumbnailUrl, if (idx == 0) 512 else 256)
        }
        val artistBmps = topArtists.mapIndexed { idx, artist ->
            val url = viewModel?.artistProfileMap?.get(artist.artist)
                ?: viewModel?.getArtistProfileImage(artist.artist)
                ?: artist.thumbnailUrl
                ?: recap.topSongs.firstOrNull { s -> s.artist.equals(artist.artist, ignoreCase = true) }?.thumbnailUrl
            loadBitmap(context, url, if (idx == 0) 512 else 256)
        }

        val collage = (songBmps + artistBmps).filterNotNull().distinct().take(9)

        RecapPreloadedArt(
            heroSongBitmap = songBmps.firstOrNull(),
            heroArtistBitmap = artistBmps.firstOrNull(),
            runnerBitmaps = songBmps.drop(1),
            artistBitmaps = artistBmps,
            collageBitmaps = collage
        )
    }

    private suspend fun loadBitmap(context: Context, url: String?, sizePx: Int): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val req = ImageRequest.Builder(context)
                .data(url)
                .size(sizePx, sizePx)
                .allowHardware(false)
                .build()
            context.imageLoader.execute(req).drawable?.toBitmap()?.asImageBitmap()
        }.getOrNull()
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    internal suspend fun exportRecapImage(
        context: Context,
        offscreenHost: ViewGroup,
        recap: PlayerSharedViewModel.ListeningRecap,
        timeRangeLabel: String,
        viewModel: PlayerSharedViewModel,
        slideTheme: RecapSlideTheme,
        fluidPalette: SpatialFluidPalette,
        chapter: SpatialRecapChapter = SpatialRecapChapter.SUMMARY_SHEET
    ): Bitmap {
        val preloaded = preloadRecapArt(context, recap, viewModel)
        val periodLabel = formatRecapPeriod(timeRangeLabel)

        val renderer = withContext(Dispatchers.Main) {
            VideoFrameRenderer(
                host = offscreenHost,
                width = EXPORT_WIDTH,
                initialHeight = EXPORT_HEIGHT
            ) {
                MaterialExpressiveTheme(
                    colorScheme = slideTheme.colorScheme,
                    motionScheme = MotionScheme.expressive()
                ) {
                    CompositionLocalProvider(LocalDensity provides Density(REFERENCE_DENSITY)) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            SpatialLiquidSilkBackdrop(
                                palette = { fluidPalette },
                                seconds = { 2.4f },
                                modifier = Modifier.fillMaxSize()
                            )
                            val artMode = when (chapter) {
                                SpatialRecapChapter.TOP_ARTIST, SpatialRecapChapter.TOP_ARTISTS_RANKED -> BackdropArtworkMode.HERO_ARTIST
                                SpatialRecapChapter.TOP_TRACKS_RANKED -> BackdropArtworkMode.HERO_TRACK
                                else -> BackdropArtworkMode.MOSAIC
                            }
                            SpatialArtworkMosaicBackdrop(
                                collageArtworks = preloaded.collageBitmaps,
                                heroArtistArt = preloaded.heroArtistBitmap,
                                heroTrackArt = preloaded.heroSongBitmap,
                                mode = artMode,
                                sway = { 1.2f },
                                tintColor = { fluidPalette.mid },
                                modifier = Modifier.fillMaxSize()
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .recapDotGrid(color = { Color.White }, alpha = { 0.08f })
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                SpatialRecapChapterStage(
                                    chapter = chapter,
                                    recap = recap,
                                    periodLabel = periodLabel,
                                    viewModel = viewModel,
                                    slideTheme = slideTheme,
                                    progress = { 1f },
                                    sway = { 0f },
                                    preloadedArt = preloaded,
                                    isExporting = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )

                                if (chapter != SpatialRecapChapter.SUMMARY_SHEET) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                            contentDescription = null,
                                            tint = slideTheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "SpatialFlow Music",
                                            fontFamily = GoogleSansFlexRecapTitle,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return try {
            withContext(Dispatchers.Main) {
                renderer.warmUp(2)
                renderer.advance(16.0)
                val frame = renderer.capture()
                // Copy before release() recycles internal frame buffers
                checkNotNull(frame.bitmap.copy(Bitmap.Config.ARGB_8888, false)) {
                    "Failed to copy exported recap frame"
                }
            }
        } finally {
            withContext(Dispatchers.Main) {
                renderer.release()
            }
        }
    }
}
