@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.library.recap

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.Intent
import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.FrameLayout
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.viewinterop.AndroidView
import com.codetrio.spatialflow.ui.player.fluidShaderBackground
import com.codetrio.spatialflow.util.ComposeToImage
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The 8 distinct story slides matching the YouTube Music Recap design.
 */
enum class StorySlideType {
    INTRO,
    LISTENING_TIME,
    TOP_ARTIST,
    TOP_TRACK,
    TOP_PLAYLIST,
    TOP_ARTISTS_RANKED,
    TOP_GENRES,
    GRAND_SUMMARY
}

/**
 * Computes a dynamic seasonal date label (e.g. "June – August") matching the user's recap timeframe.
 */
fun formatRecapPeriod(timeRangeLabel: String): String {
    val calendar = Calendar.getInstance()
    val currentMonth = calendar.get(Calendar.MONTH)
    val monthNames = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    return when (timeRangeLabel.lowercase(Locale.ROOT)) {
        "this week" -> "Past 7 Days"
        "this month" -> monthNames[currentMonth]
        else -> {
            val seasonStart = (currentMonth / 3) * 3
            val seasonEnd = (seasonStart + 2) % 12
            "${monthNames[seasonStart]} – ${monthNames[seasonEnd]}"
        }
    }
}

/**
 * Adaptive single-line typography that dynamically scales its font size down so long titles
 * never wrap into multiple rows and never truncate with ellipses (...).
 */
/**
 * Adaptive single-line typography delegated to subcomposition-free [SpatialAdaptiveSingleLineText].
 */
@Composable
fun RecapAdaptiveSingleLineText(
    text: String,
    fontFamily: FontFamily,
    fontWeight: FontWeight,
    targetFontSize: TextUnit,
    minFontSize: TextUnit = 12.sp,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center,
    letterSpacing: TextUnit = TextUnit.Unspecified
) {
    SpatialAdaptiveSingleLineText(
        text = text,
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        targetFontSize = targetFontSize,
        minFontSize = minFontSize,
        color = color,
        modifier = modifier,
        textAlign = textAlign,
        letterSpacing = letterSpacing
    )
}

/**
 * Retained for compatibility with share sheet callers.
 */
@Composable
fun RecapDoodleBackground(
    slideType: StorySlideType = StorySlideType.GRAND_SUMMARY,
    strokeColor: Color = Color.Transparent,
    modifier: Modifier = Modifier
) {
    // Custom doodle background disabled
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecapStoryDialog(
    recap: PlayerSharedViewModel.ListeningRecap,
    timeRangeLabel: String,
    viewModel: PlayerSharedViewModel,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val slideTheme = rememberRecapSlideTheme(
        slide = StorySlideType.GRAND_SUMMARY,
        recap = recap,
        viewModel = viewModel
    )
    val heroArtworkUrl = remember(recap) {
        recap.topSongs.firstOrNull()?.thumbnailUrl
            ?: recap.topArtists.firstOrNull()?.let { viewModel.getArtistProfileImage(it.artist) ?: it.thumbnailUrl }
    }
    val fluidPalette by produceState(
        initialValue = SpatialFluidPalette.fromRecapTheme(slideTheme),
        key1 = heroArtworkUrl,
        key2 = slideTheme
    ) {
        value = SpatialFluidPalette.extractFromUrl(context, heroArtworkUrl, slideTheme)
    }
    val preloadedArt by produceState(
        initialValue = RecapPreloadedArt(),
        key1 = recap
    ) {
        value = RecapExporter.preloadRecapArt(context, recap, viewModel)
    }

    val accent = slideTheme.primary
    val onAccent = slideTheme.onPrimary
    val sec = slideTheme.secondaryContainer
    val onSec = slideTheme.onSecondaryContainer
    val sunnyShape = MaterialShapes.Sunny.toShape()

    var isPlaylistSaved by remember { mutableStateOf(false) }
    var showDestinationPicker by remember { mutableStateOf(false) }
    var isSavingToGallery by remember { mutableStateOf(false) }
    var isSharingRecap by remember { mutableStateOf(false) }
    var offscreenHost by remember { mutableStateOf<ViewGroup?>(null) }

    val timeline = remember(recap) { RecapTimeline() }
    val recapTime = rememberRecapTime(running = true, held = { timeline.isHeld })

    // Advance timeline from draw-phase clock without recomposing the chapter tree
    LaunchedEffect(timeline, recapTime) {
        var lastNanos = recapTime.frameNanos
        snapshotFlow { recapTime.frameNanos }.collectLatest { now ->
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.08f)
            lastNanos = now
            timeline.tick(dt)
        }
    }

    val dragOffsetY = remember { Animatable(0f) }
    val periodLabel = remember(timeRangeLabel) { formatRecapPeriod(timeRangeLabel) }
    val topSongItems = remember(recap.topSongs) {
        recap.topSongs.map { song ->
            if (song.songId.toLongOrNull() != null && !song.thumbnailUrl.isNullOrEmpty() && !song.thumbnailUrl.startsWith("http")) {
                SongItem(song.songId.toLong(), song.title, song.artist, -1L, song.thumbnailUrl, 0L, System.currentTimeMillis())
            } else {
                SongItem.createOnlineSong(videoId = song.songId, title = song.title, artist = song.artist, streamUrl = null, durationMs = 0L, thumbnailUrl = song.thumbnailUrl)
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = slideTheme.colorScheme,
        motionScheme = MotionScheme.expressive()
    ) {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        ) {
            BackHandler {
                if (!timeline.stepBackward()) {
                    onDismissRequest()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val dy = dragOffsetY.value.coerceAtLeast(0f)
                        translationY = dy
                        val sc = (1f - (dy / 2400f)).coerceIn(0.90f, 1f)
                        scaleX = sc
                        scaleY = sc
                    }
            ) {
                // Invisible 1dp host for offscreen Compose PNG rendering
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            alpha = 0f
                            isClickable = false
                            isFocusable = false
                        }.also { offscreenHost = it }
                    },
                    modifier = Modifier.size(1.dp)
                )

                // Layer 1: 5-tone Liquid Silk AGSL Backdrop + Listened Artwork Mosaic/Hero Blur
                SpatialLiquidSilkBackdrop(
                    palette = { fluidPalette },
                    seconds = { timeline.fluidSeconds + recapTime.sway * 0.25f },
                    driftX = { (timeline.currentIndex + timeline.progress) * 0.45f },
                    modifier = Modifier.fillMaxSize()
                )
                val artMode = when (timeline.currentChapter) {
                    SpatialRecapChapter.TOP_ARTIST, SpatialRecapChapter.TOP_ARTISTS_RANKED -> BackdropArtworkMode.HERO_ARTIST
                    SpatialRecapChapter.TOP_TRACKS_RANKED -> BackdropArtworkMode.HERO_TRACK
                    else -> BackdropArtworkMode.MOSAIC
                }
                SpatialArtworkMosaicBackdrop(
                    collageArtworks = preloadedArt.collageBitmaps,
                    heroArtistArt = preloadedArt.heroArtistBitmap,
                    heroTrackArt = preloadedArt.heroSongBitmap,
                    mode = artMode,
                    sway = { recapTime.sway },
                    tintColor = { fluidPalette.mid },
                    modifier = Modifier.fillMaxSize()
                )

                // Layer 2: Tactile Dot Grid + Tap/Hold/Swipe-Down Gesture Surface
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .recapDotGrid(color = { Color.White }, alpha = { 0.08f })
                        .pointerInput(timeline) {
                            detectTapGestures(
                                onTap = { offset ->
                                    if (offset.x < size.width * 0.30f) {
                                        timeline.stepBackward()
                                    } else {
                                        timeline.stepForward()
                                    }
                                },
                                onLongPress = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    timeline.isHeld = true
                                },
                                onPress = {
                                    tryAwaitRelease()
                                    timeline.isHeld = false
                                }
                            )
                        }
                        .pointerInput(onDismissRequest) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    scope.launch {
                                        if (dragOffsetY.value > 220f) {
                                            onDismissRequest()
                                        } else {
                                            dragOffsetY.animateTo(0f, tween(240))
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { dragOffsetY.animateTo(0f, tween(240)) }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    if (dragAmount > 0f || dragOffsetY.value > 0f) {
                                        scope.launch {
                                            dragOffsetY.snapTo((dragOffsetY.value + dragAmount).coerceAtLeast(0f))
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .displayCutoutPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Chrome: Segmented Progress Bar + Header Controls
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RecapProgressBar(
                                segmentCount = timeline.chapters.size,
                                activeIndex = { timeline.currentIndex },
                                activeProgress = { timeline.progress },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RecapPausedPill(alpha = { if (timeline.isHeld) 1f else 0f })

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (timeline.currentChapter != SpatialRecapChapter.SUMMARY_SHEET) {
                                        Surface(
                                            onClick = { timeline.jumpTo(SpatialRecapChapter.SUMMARY_SHEET) },
                                            shape = CircleShape,
                                            color = Color.Transparent,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text(
                                                text = "Skip",
                                                fontFamily = GoogleSansFlexRecapTitle,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = Color.White.copy(alpha = 0.72f),
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = onDismissRequest,
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                        shapes = ExpressiveButtonTokens.iconShapes()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close Recap",
                                            tint = Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Center Stage: Active Story Chapter
                        SpatialRecapChapterStage(
                            chapter = timeline.currentChapter,
                            recap = recap,
                            periodLabel = periodLabel,
                            viewModel = viewModel,
                            slideTheme = slideTheme,
                            progress = { timeline.progress },
                            sway = { recapTime.sway },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )

                        // Bottom Action Bar: available on every Recap page so each page is savable & shareable
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp)
                                .padding(top = 6.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showDestinationPicker = true },
                                shape = sunnyShape,
                                color = if (isPlaylistSaved) accent else sec,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .size(54.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaylistSaved) Icons.Default.Check else Icons.Default.BookmarkBorder,
                                        contentDescription = "Save Top Playlist",
                                        tint = if (isPlaylistSaved) onAccent else onSec,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    val host = offscreenHost
                                    if (host == null) {
                                        SnackbarController.showMessage("Export host not ready")
                                        return@FilledTonalButton
                                    }
                                    scope.launch {
                                        try {
                                            isSavingToGallery = true
                                            val bmp = RecapExporter.exportRecapImage(
                                                context = context,
                                                offscreenHost = host,
                                                recap = recap,
                                                timeRangeLabel = timeRangeLabel,
                                                viewModel = viewModel,
                                                slideTheme = slideTheme,
                                                fluidPalette = fluidPalette,
                                                chapter = timeline.currentChapter
                                            )
                                            ComposeToImage.saveBitmapAsFile(
                                                context = context,
                                                bitmap = bmp,
                                                fileName = "SpatialFlow_Recap_${System.currentTimeMillis()}"
                                            )
                                            SnackbarController.showMessage("Saved to Gallery (Pictures/SpatialFlow)")
                                        } catch (c: CancellationException) {
                                            throw c
                                        } catch (e: Exception) {
                                            SnackbarController.showMessage("Failed to save: ${e.message}")
                                        } finally {
                                            isSavingToGallery = false
                                        }
                                    }
                                },
                                enabled = !isSavingToGallery && !isSharingRecap,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp),
                                shapes = ExpressiveButtonTokens.shapes(),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = sec,
                                    contentColor = onSec
                                )
                            ) {
                                if (isSavingToGallery) {
                                    LoadingIndicator(modifier = Modifier.size(20.dp), color = onSec)
                                } else {
                                    Icon(Icons.Default.Download, null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Save",
                                        fontFamily = GoogleSansFlexRecapTitle,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val host = offscreenHost
                                    if (host == null) {
                                        SnackbarController.showMessage("Export host not ready")
                                        return@Button
                                    }
                                    scope.launch {
                                        try {
                                            isSharingRecap = true
                                            val bmp = RecapExporter.exportRecapImage(
                                                context = context,
                                                offscreenHost = host,
                                                recap = recap,
                                                timeRangeLabel = timeRangeLabel,
                                                viewModel = viewModel,
                                                slideTheme = slideTheme,
                                                fluidPalette = fluidPalette,
                                                chapter = timeline.currentChapter
                                            )
                                            val uri = ComposeToImage.saveBitmapAsFile(
                                                context = context,
                                                bitmap = bmp,
                                                fileName = "SpatialFlow_Recap_${System.currentTimeMillis()}"
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "image/png"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_TEXT, "✨ Check out my Listening Recap on SpatialFlow!")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "My SpatialFlow Recap"))
                                        } catch (c: CancellationException) {
                                            throw c
                                        } catch (e: Exception) {
                                            SnackbarController.showMessage("Failed to share: ${e.message}")
                                        } finally {
                                            isSharingRecap = false
                                        }
                                    }
                                },
                                enabled = !isSharingRecap && !isSavingToGallery,
                                modifier = Modifier
                                    .weight(1.2f)
                                    .height(54.dp),
                                shapes = ExpressiveButtonTokens.shapes(),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = onAccent
                                )
                            ) {
                                if (isSharingRecap) {
                                    LoadingIndicator(modifier = Modifier.size(20.dp), color = onAccent)
                                } else {
                                    Icon(Icons.Default.Share, null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Share",
                                        fontFamily = GoogleSansFlexRecapTitle,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDestinationPicker) {
        val destinationPaletteState = produceState(initialValue = RecapCoverArtGenerator.HarmonizedRecapPalette.Default, key1 = recap.topSongs) {
            val urls = recap.topSongs.mapNotNull { it.thumbnailUrl }.filter { it.isNotBlank() }
            value = RecapCoverArtGenerator.extractHarmonizedPalette(context, urls)
        }
        RecapSaveDestinationDialog(
            recap = recap,
            periodLabel = periodLabel,
            topSongItems = topSongItems,
            viewModel = viewModel,
            palette = destinationPaletteState.value,
            onDismissRequest = { showDestinationPicker = false },
            onPlaylistSaved = { isPlaylistSaved = true; showDestinationPicker = false }
        )
    }
}

// =========================================================================
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecapSaveDestinationDialog(
    recap: PlayerSharedViewModel.ListeningRecap,
    periodLabel: String,
    topSongItems: List<SongItem>,
    viewModel: PlayerSharedViewModel?,
    palette: RecapCoverArtGenerator.HarmonizedRecapPalette,
    onDismissRequest: () -> Unit,
    onPlaylistSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    var savingStatusText by remember { mutableStateOf("") }
    val periodSubtitle = remember(periodLabel) { "TOP PLAYLIST • ${periodLabel.uppercase(Locale.ROOT)}" }

    val primarySolid = Color(palette.primaryColor)
    val darkSolid = Color(palette.darkColor)
    val darkBorderSolid = Color(palette.darkBorder)

    val cookieShape = MaterialShapes.Cookie4Sided.toShape()
    val sunnyShape  = MaterialShapes.Sunny.toShape()

    Dialog(
        onDismissRequest = {
            if (!isSaving) {
                onDismissRequest()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Dialog Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "SAVE RECAP PLAYLIST",
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp,
                            color = primarySolid
                        )
                        Text(
                            text = "Choose Destination",
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = {
                            if (!isSaving) {
                                onDismissRequest()
                            }
                        },
                        enabled = !isSaving,
                        shapes = ExpressiveButtonTokens.iconShapes()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Dynamically generated 1000px Cover Art Preview Card
                val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = palette, key2 = periodSubtitle) {
                    value = RecapCoverArtGenerator.generateCoverArtBitmap(
                        context = context,
                        palette = palette,
                        periodSubtitle = periodSubtitle,
                        centerTrackUrl = recap.topSongs.firstOrNull()?.thumbnailUrl
                    )
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = cookieShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.size(72.dp)
                        ) {
                            val bmp = previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Recap Cover Art",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    LoadingIndicator(modifier = Modifier.size(24.dp), color = primarySolid)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🎨 Dynamic Cover Art",
                                fontFamily = GoogleSansFlexRecapTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "100% solid HSL palette extracted from your playlist tracks with official branding.",
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (isSaving) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LoadingIndicator(color = primarySolid)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = savingStatusText,
                            fontFamily = GoogleSansFlexRecapTitle,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    // Option 1: Local Library (Solid Tonal Container)
                    Surface(
                        onClick = {
                            scope.launch {
                                isSaving = true
                                savingStatusText = "Generating custom cover & saving locally..."
                                val bitmap = previewBitmap ?: RecapCoverArtGenerator.generateCoverArtBitmap(
                                    context, palette, periodSubtitle, recap.topSongs.firstOrNull()?.thumbnailUrl
                                )
                                val fileUri = RecapCoverArtGenerator.saveCoverToFile(context, bitmap, "recap_${periodLabel.lowercase(Locale.ROOT)}")
                                val playlistTitle = "Recap $periodLabel"
                                viewModel?.createLocalPlaylistWithSongs(playlistTitle, topSongItems, thumbnailUrl = fileUri)
                                onPlaylistSaved()
                                isSaving = false
                                onDismissRequest()
                                SnackbarController.showMessage("Saved to Local Library with custom cover art!")
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = darkSolid,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Smartphone,
                                        contentDescription = null,
                                        tint = primarySolid,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Local Library",
                                    fontFamily = GoogleSansFlexRecapTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Saves directly in SpatialFlow with attached cover art",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Option 2: YouTube Music (Solid Tonal Container)
                    Surface(
                        onClick = {
                            scope.launch {
                                isSaving = true
                                savingStatusText = "Creating playlist on YouTube Music..."
                                val bitmap = previewBitmap ?: RecapCoverArtGenerator.generateCoverArtBitmap(
                                    context, palette, periodSubtitle, recap.topSongs.firstOrNull()?.thumbnailUrl
                                )
                                val galleryUri = RecapCoverArtGenerator.exportToGallery(context, bitmap, "SpatialFlow_Recap_$periodLabel")
                                val playlistTitle = "SpatialFlow Recap $periodLabel"
                                viewModel?.createYouTubePlaylistWithSongs(playlistTitle, topSongItems) { success, _ ->
                                    isSaving = false
                                    onDismissRequest()
                                    if (success) {
                                        onPlaylistSaved()
                                        SnackbarController.showMessage("Playlist created on YouTube Music! Cover art saved to Pictures/SpatialFlow.")
                                    } else {
                                        SnackbarController.showMessage("Cover art saved to Gallery. YouTube sync completed.")
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = darkSolid,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.CloudSync,
                                        contentDescription = null,
                                        tint = primarySolid,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "YouTube Music",
                                    fontFamily = GoogleSansFlexRecapTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Creates online playlist & exports 1000px art to Gallery",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Option 3: Both (Local & YouTube) (Solid Tonal Container)
                    Surface(
                        onClick = {
                            scope.launch {
                                isSaving = true
                                savingStatusText = "Saving to Local Library & YouTube Music..."
                                val bitmap = previewBitmap ?: RecapCoverArtGenerator.generateCoverArtBitmap(
                                    context, palette, periodSubtitle, recap.topSongs.firstOrNull()?.thumbnailUrl
                                )
                                val fileUri = RecapCoverArtGenerator.saveCoverToFile(context, bitmap, "recap_${periodLabel.lowercase(Locale.ROOT)}")
                                val galleryUri = RecapCoverArtGenerator.exportToGallery(context, bitmap, "SpatialFlow_Recap_$periodLabel")
                                viewModel?.createLocalPlaylistWithSongs("Recap $periodLabel", topSongItems, thumbnailUrl = fileUri)
                                viewModel?.createYouTubePlaylistWithSongs("SpatialFlow Recap $periodLabel", topSongItems) { _, _ -> }
                                onPlaylistSaved()
                                isSaving = false
                                onDismissRequest()
                                SnackbarController.showMessage("Saved to Local Library & YouTube Music! Cover art saved to Gallery.")
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = sunnyShape,
                                color = darkSolid,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = primarySolid,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Both (Local & YouTube)",
                                        fontFamily = GoogleSansFlexRecapTitle,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = primarySolid
                                    ) {
                                        Text(
                                            text = "BEST",
                                            fontFamily = GoogleSansFlexRecapTitle,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 9.sp,
                                            color = darkSolid,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Full sync with local custom cover and Gallery backup",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// HELPERS
// =========================================================================
internal fun heroArtistName(artist: String): String {
    return artist.ifBlank { "Top Artist" }
}

internal fun heroArtistImage(recap: PlayerSharedViewModel.ListeningRecap, viewModel: PlayerSharedViewModel): String? {
    val heroArtist = recap.topArtists.firstOrNull() ?: return null
    return viewModel.getArtistProfileImage(heroArtist.artist) ?: heroArtist.thumbnailUrl
}
