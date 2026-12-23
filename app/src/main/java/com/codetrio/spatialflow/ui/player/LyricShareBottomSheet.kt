@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.player

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.viewinterop.AndroidView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Add
import com.codetrio.spatialflow.ui.theme.FontManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.minimumInteractiveComponentSize
import com.codetrio.spatialflow.ui.player.share.theme.ShareBackdropSource
import com.codetrio.spatialflow.ui.player.share.theme.ShareVideoBackgroundPolicy
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtwork
import com.codetrio.spatialflow.ui.player.share.LyricsShareSession
import com.codetrio.spatialflow.ui.player.share.ShareFlight
import com.codetrio.spatialflow.ui.player.share.ShareFlightSource
import com.codetrio.spatialflow.ui.player.share.ShareSong
import com.codetrio.spatialflow.ui.player.share.pressBounce
import com.codetrio.spatialflow.ui.player.share.shake
import com.codetrio.spatialflow.ui.player.share.theme.ShareSeasonalTheme
import com.codetrio.spatialflow.util.ComposeToImage
import com.codetrio.spatialflow.util.LyricsAudioExportException
import com.codetrio.spatialflow.util.LyricsVideoExporter
import com.codetrio.spatialflow.util.computeLyricsVideoClipWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Sweep delay for cascading selection ripple */
private const val SweepStepMs = 28L

/** PopupSpring for sheet physics */
private val PopupSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessLow,
    visibilityThreshold = 0.0005f,
)

/**
 * SpatialFlow's Native Lyrics Share Bottom Sheet powered by the spring-physics animation system:
 * - Held line lifts, zooms 1.07x with soft glow, and swoops along a curved trajectory into its row.
 * - Rows cascade in with easeOutBack overshoot from top (-40dp) and bottom (+40dp).
 * - Full Apple Music styled Live Card Preview with custom aspect ratio, theme, and alignment controls.
 * - Direct export actions: Share Image Card (ComposeToImage), Copy Formatted Text, Instagram Story.
 * - Dismissal plays the master clock in reverse at 2x speed, returning the held line back into the lyrics list.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricShareBottomSheet(
    currentSong: SongItem?,
    allLyrics: List<LyricLine>,
    initialLine: LyricLine,
    canvasArtwork: CanvasArtwork? = null,
    flightSource: ShareFlightSource? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var isExportingImage by remember { mutableStateOf(false) }
    var isExportingVideo by remember { mutableStateOf(false) }
    var videoExportProgress by remember { mutableFloatStateOf(0f) }
    var videoExportStage by remember { mutableStateOf("Preparing...") }
    var videoExportJob by remember { mutableStateOf<Job?>(null) }
    var audioErrorMessage by remember { mutableStateOf<String?>(null) }
    var pendingRetryExport by remember { mutableStateOf<Pair<LyricsShareImageOptions, Boolean>?>(null) }
    var offscreenHost by remember { mutableStateOf<ViewGroup?>(null) }
    var step by remember { mutableStateOf(ShareSheetStep.PICK_LYRICS) }

    // Filter out interlude lines
    val selectableLyrics = remember(allLyrics) {
        allLyrics.filter { !it.isInterlude && it.content.isNotBlank() }
    }

    val initialIndex = remember(selectableLyrics, initialLine) {
        val idx = selectableLyrics.indexOfFirst {
            it.startTimeMs == initialLine.startTimeMs && it.content == initialLine.content
        }
        if (idx >= 0) idx else 0
    }

    // ── Unified Session & Master Clock ──
    val session = remember(currentSong, selectableLyrics, initialIndex) {
        LyricsShareSession(
            song = ShareSong(
                title = currentSong?.title ?: "Unknown Title",
                artist = currentSong?.artist ?: "Unknown Artist",
                thumbnailUrl = currentSong?.getAlbumArtUri()?.toString()
            ),
            lines = selectableLyrics.map { it.content.trim() },
            entries = selectableLyrics,
            held = initialIndex,
            flightSource = flightSource
        )
    }

    // Bind current theme colors to session so flight and picker match seamlessly
    val targetRowContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val unselectedRowContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.22f)
    val unselectedRowTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    SideEffect {
        session.targetRowContainerColor = targetRowContainerColor
        session.unselectedRowContainerColor = unselectedRowContainerColor
        session.targetRowTextColor = Color.White
        session.unselectedRowTextColor = unselectedRowTextColor
    }

    val selectedLines = remember(session.range, selectableLyrics) {
        session.range?.mapNotNull { selectableLyrics.getOrNull(it) } ?: emptyList()
    }

    val totalCharacters = remember(selectedLines) {
        selectedLines.sumOf { it.content.length }
    }

    // Studio Customization State (persist Share font, video blur & brightness; default to app active font)
    val sharePrefs = remember(context) {
        context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
    }
    var shareOptions by remember {
        mutableStateOf(
            LyricsShareImageOptions(
                fontKey = sharePrefs.getString("share_lyrics_font_key", null)
                    ?.takeIf { it.isNotBlank() }
                    ?: FontManager.activeFontKey,
                videoBlur = sharePrefs.getFloat(
                    "share_lyrics_video_blur",
                    ShareVideoBackgroundPolicy.DEFAULT_VIDEO_BLUR
                ).coerceIn(0f, 1f),
                videoBrightness = sharePrefs.getFloat(
                    "share_lyrics_video_brightness",
                    ShareVideoBackgroundPolicy.DEFAULT_VIDEO_BRIGHTNESS
                ).coerceIn(
                    ShareVideoBackgroundPolicy.MIN_VIDEO_BRIGHTNESS,
                    ShareVideoBackgroundPolicy.MAX_VIDEO_BRIGHTNESS
                ),
            )
        )
    }
    var customFonts by remember { mutableStateOf<List<FontManager.CustomFontItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        customFonts = FontManager.getCustomFontsAsync(context)
    }
    val fontImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = FontManager.importCustomFontAsync(context, uri)
                res.onSuccess { item ->
                    customFonts = FontManager.getCustomFontsAsync(context)
                    val newKey = "custom_${item.id}"
                    sharePrefs.edit().putString("share_lyrics_font_key", newKey).apply()
                    shareOptions = shareOptions.copy(fontKey = newKey)
                    SnackbarController.showMessage("Imported font: ${item.displayName}")
                }.onFailure { err ->
                    SnackbarController.showMessage("Failed to load font: ${err.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }
    val isVideoMode = shareOptions.format == LyricsShareFormat.VIDEO

    val clipWindow = remember(selectedLines, selectableLyrics, currentSong?.duration, isVideoMode) {
        if (isVideoMode && selectedLines.isNotEmpty()) {
            computeLyricsVideoClipWindow(selectedLines, selectableLyrics, currentSong?.duration ?: 0L)
        } else null
    }

    // Canvas / Fluid / Solid backdrop choice (shared with LyricsVideoExporter)
    var userBackdropOverride by remember(currentSong?.videoId) { mutableStateOf<ShareBackdropSource?>(null) }

    val (canvasPrimaryUrl, _) = remember(canvasArtwork) {
        ShareVideoBackgroundPolicy.resolveCanvasUrls(canvasArtwork)
    }
    val hasCanvasArtwork = !canvasPrimaryUrl.isNullOrBlank()
    val backdropChoice = remember(
        shareOptions.theme,
        hasCanvasArtwork,
        userBackdropOverride,
    ) {
        ShareVideoBackgroundPolicy.resolveShareBackdropSource(
            isFluidTheme = shareOptions.theme == LyricsShareTheme.FLUID,
            hasCanvas = hasCanvasArtwork,
            forcedSource = userBackdropOverride,
        )
    }
    val isCanvasBackdropActive = shareOptions.theme == LyricsShareTheme.FLUID &&
        backdropChoice == ShareBackdropSource.CANVAS && hasCanvasArtwork

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        EdgeToEdgeDialogWindow()
        var sheetOffset by remember { mutableFloatStateOf(1f) }
        var isClosing by remember { mutableStateOf(false) }

        val dismissAnimated: () -> Unit = {
            if (!isClosing) {
                isClosing = true
                coroutineScope.launch {
                    val job1 = launch { session.choreography.playBackward() }
                    val job2 = launch {
                        androidx.compose.animation.core.animate(
                            initialValue = sheetOffset,
                            targetValue = 1f,
                            animationSpec = PopupSpring
                        ) { value, _ -> sheetOffset = value }
                    }
                    job1.join()
                    job2.join()
                    onDismiss()
                }
            }
        }

        BackHandler(enabled = !isClosing) {
            when (step) {
                ShareSheetStep.CUSTOMIZE -> step = ShareSheetStep.CHOOSE_FORMAT
                ShareSheetStep.CHOOSE_FORMAT -> step = ShareSheetStep.PICK_LYRICS
                ShareSheetStep.PICK_LYRICS -> dismissAnimated()
            }
        }

        LaunchedEffect(Unit) {
            launch { session.choreography.playForward() }
            launch {
                androidx.compose.animation.core.animate(
                    initialValue = 1f,
                    targetValue = 0f,
                    animationSpec = PopupSpring
                ) { value, _ -> sheetOffset = value }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val exportColorScheme = MaterialTheme.colorScheme
            val exportTypography = MaterialTheme.typography
            val launchVideoShare: (LyricsShareImageOptions, Boolean) -> Unit = { exportOptions, toStory ->
                val host = offscreenHost
                if (host == null) {
                    SnackbarController.showMessage("Video host not ready")
                } else {
                    videoExportJob?.cancel()
                    videoExportProgress = 0f
                    videoExportStage = "Preparing video..."
                    isExportingVideo = true
                    videoExportJob = coroutineScope.launch {
                        try {
                            val uri = LyricsVideoExporter.exportLyricsVideo(
                                context = context,
                                offscreenHost = host,
                                colorScheme = exportColorScheme,
                                typography = exportTypography,
                                song = currentSong,
                                canvasArtwork = canvasArtwork,
                                selectedLines = selectedLines,
                                allLyrics = allLyrics,
                                options = exportOptions,
                                forcedBackdrop = userBackdropOverride,
                                onProgress = { progress, stage ->
                                    videoExportProgress = progress
                                    videoExportStage = stage
                                }
                            )
                            if (toStory) {
                                val igIntent = Intent("com.instagram.share.ADD_TO_STORY").apply {
                                    setDataAndType(uri, "video/mp4")
                                    setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    setPackage("com.instagram.android")
                                }
                                try {
                                    context.startActivity(igIntent)
                                } catch (_: Exception) {
                                    val fallback = Intent(Intent.ACTION_SEND).apply {
                                        type = "video/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(fallback, "Share Lyrics Video"))
                                }
                            } else {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Lyrics Video"))
                            }
                            dismissAnimated()
                        } catch (_: CancellationException) {
                            SnackbarController.showMessage("Video export cancelled")
                        } catch (e: LyricsAudioExportException) {
                            pendingRetryExport = exportOptions to toStory
                            audioErrorMessage = e.message ?: "Could not load synced audio for export."
                        } catch (e: Exception) {
                            SnackbarController.showMessage("Failed to export video: ${e.message}")
                        } finally {
                            isExportingVideo = false
                            videoExportJob = null
                        }
                    }
                }
            }
            // Hidden offscreen ViewGroup host for Media3 Transformer Compose frame capture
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
            val parentHeight = constraints.maxHeight.toFloat()
            val sheetHeightFraction = 0.90f
            val sheetHeightPx = parentHeight * sheetHeightFraction

            // Dim Backdrop Scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.55f * (1f - sheetOffset).coerceIn(0f, 1f) }
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = dismissAnimated
                    )
            )

            // Bottom Sheet Container
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (parentHeight * sheetHeightFraction / LocalView.current.resources.displayMetrics.density).dp)
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        translationY = sheetOffset * sheetHeightPx
                    },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 10.dp, bottom = 20.dp)
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Handle Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.28f))
                        )
                    }

                    // ── TOP HEADER (Material 3 Expressive) ──
                    val clipSec = ((clipWindow?.durationMs ?: 0L) / 100f).roundToInt() / 10f
                    val bgLabel = when {
                        shareOptions.theme == LyricsShareTheme.STATIC -> "Solid"
                        backdropChoice == ShareBackdropSource.CANVAS && hasCanvasArtwork -> "Animated Canvas"
                        else -> "Fluid Motion"
                    }
                    val ratioLabel = when (shareOptions.aspectRatio) {
                        LyricsShareAspectRatio.SQUARE_1_1 -> "1:1"
                        LyricsShareAspectRatio.PORTRAIT_4_5 -> "4:5"
                        LyricsShareAspectRatio.STORY_9_16 -> "9:16"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (step != ShareSheetStep.PICK_LYRICS) {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        step = when (step) {
                                            ShareSheetStep.CUSTOMIZE -> ShareSheetStep.CHOOSE_FORMAT
                                            ShareSheetStep.CHOOSE_FORMAT -> ShareSheetStep.PICK_LYRICS
                                            ShareSheetStep.PICK_LYRICS -> ShareSheetStep.PICK_LYRICS
                                        }
                                    },
                                    shapes = ExpressiveButtonTokens.iconShapes()
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back"
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (step) {
                                        ShareSheetStep.PICK_LYRICS ->
                                            "${selectedLines.size} ${if (selectedLines.size == 1) "Line" else "Lines"} Selected"
                                        ShareSheetStep.CHOOSE_FORMAT -> "Choose Format"
                                        ShareSheetStep.CUSTOMIZE ->
                                            if (isVideoMode) "Customize Video" else "Customize Image"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when (step) {
                                        ShareSheetStep.PICK_LYRICS ->
                                            "$totalCharacters of 450 characters"
                                        ShareSheetStep.CHOOSE_FORMAT ->
                                            "Tap Video or Image to customize"
                                        ShareSheetStep.CUSTOMIZE ->
                                            if (isVideoMode) {
                                                "${clipSec}s • ${shareOptions.videoQuality.label} • $bgLabel"
                                            } else {
                                                "$ratioLabel • ${selectedLines.size} ${if (selectedLines.size == 1) "line" else "lines"}"
                                            }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (step == ShareSheetStep.PICK_LYRICS && totalCharacters > 450) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }

                        IconButton(onClick = dismissAnimated, shapes = ExpressiveButtonTokens.iconShapes()) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            val enter = slideInHorizontally(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
                            ) { fullWidth -> if (forward) fullWidth / 4 else -fullWidth / 4 } + fadeIn(tween(180))
                            val exit = slideOutHorizontally(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
                            ) { fullWidth -> if (forward) -fullWidth / 4 else fullWidth / 4 } + fadeOut(tween(140))
                            enter togetherWith exit
                        },
                        label = "ShareSheetStepTransition",
                        modifier = Modifier.fillMaxWidth()
                    ) { currentStep ->
                        when (currentStep) {
                            ShareSheetStep.PICK_LYRICS -> {
                                val charProgress by animateFloatAsState(
                                    targetValue = (totalCharacters / 450f).coerceIn(0f, 1f),
                                    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                                    label = "LyricsSelectionProgress"
                                )
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    LinearProgressIndicator(
                                        progress = { charProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape),
                                        color = if (totalCharacters >= 450) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                    )

                                    LazyColumn(
                                        state = session.choreography.listState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 440.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        itemsIndexed(
                                            items = selectableLyrics,
                                            key = { idx, line -> line.startTimeMs * 31L + idx },
                                            contentType = { _, _ -> "lyric_share_item" }
                                        ) { index, line ->
                                            val isSelected = session.isPicked(index)
                                            val shakeAnim = remember { Animatable(0f) }
                                            val interactionSource = remember { MutableInteractionSource() }

                                            val fill = remember { Animatable(if (isSelected) 1f else 0f) }
                                            LaunchedEffect(isSelected) {
                                                delay((abs(index - session.sweepFrom) * SweepStepMs).coerceAtMost(280L))
                                                fill.animateTo(if (isSelected) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f))
                                            }

                                            val blocked = !isSelected && !session.canPick(index)
                                            val blockedAlpha by animateFloatAsState(
                                                targetValue = if (blocked) 0.38f else 1f,
                                                animationSpec = tween(220),
                                                label = "lineBlockedAlpha"
                                            )

                                            val itemShape = RoundedCornerShape(16.dp)

                                            val bubbleColor = androidx.compose.ui.graphics.lerp(
                                                session.unselectedRowContainerColor,
                                                session.targetRowContainerColor,
                                                fill.value
                                            )

                                            val textColor = androidx.compose.ui.graphics.lerp(
                                                session.unselectedRowTextColor,
                                                session.targetRowTextColor,
                                                fill.value
                                            )

                                            Box(
                                                modifier = Modifier
                                                    .pressBounce(interactionSource, pressedScale = 0.97f)
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .graphicsLayer {
                                                        alpha = blockedAlpha
                                                        translationX = shakeAnim.value
                                                        with(session.choreography) { applyRowArrival(index) }
                                                    }
                                                    .then(if (index == session.held) Modifier.onPlaced { session.flightTarget = it } else Modifier)
                                                    .clip(itemShape)
                                                    .background(bubbleColor)
                                                    .clickable(interactionSource = interactionSource, indication = null) {
                                                        if (session.toggle(index)) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        } else {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            coroutineScope.shake(shakeAnim)
                                                            if (selectedLines.size >= 12) {
                                                                SnackbarController.showMessage("Maximum 12 lines reached")
                                                            } else {
                                                                SnackbarController.showMessage("Character limit reached (450 max)")
                                                            }
                                                        }
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Text(
                                                    text = line.content,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = textColor
                                                )
                                            }
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            step = ShareSheetStep.CHOOSE_FORMAT
                                        },
                                        enabled = selectedLines.isNotEmpty(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp),
                                        shapes = ExpressiveButtonTokens.shapes()) {
                                        Text(
                                            text = "Continue",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            ShareSheetStep.CHOOSE_FORMAT -> {
                                val sortedLines = remember(selectedLines) { selectedLines.sortedBy { it.startTimeMs } }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    // Side-by-side Full Video Preview
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            shareOptions = shareOptions.copy(
                                                format = LyricsShareFormat.VIDEO,
                                                aspectRatio = LyricsShareAspectRatio.STORY_9_16
                                            )
                                            step = ShareSheetStep.CUSTOMIZE
                                        },
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                                        border = BorderStroke(
                                            width = 1.5.dp,
                                            color = if (shareOptions.format == LyricsShareFormat.VIDEO) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            }
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(9f / 16f)
                                                    .clip(RoundedCornerShape(16.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                LyricsVideoCard(
                                                    currentSong = currentSong,
                                                    selectedLines = selectedLines,
                                                    allLyrics = allLyrics,
                                                    options = shareOptions.copy(
                                                        format = LyricsShareFormat.VIDEO,
                                                        aspectRatio = LyricsShareAspectRatio.STORY_9_16
                                                    ),
                                                    canvasArtwork = canvasArtwork,
                                                    isPreviewActive = !isExportingVideo && !isClosing,
                                                    forcedBackdrop = userBackdropOverride,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Movie,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = "Video",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Text(
                                                    text = "${clipSec}s animated clip",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    // Side-by-side Full Image Preview
                                    Surface(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (selectedLines.size > 12 || totalCharacters > 450) {
                                                session.resetToHeld()
                                            }
                                            shareOptions = shareOptions.copy(format = LyricsShareFormat.IMAGE)
                                            step = ShareSheetStep.CUSTOMIZE
                                        },
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                                        border = BorderStroke(
                                            width = 1.5.dp,
                                            color = if (shareOptions.format == LyricsShareFormat.IMAGE) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            }
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(9f / 16f)
                                                    .clip(RoundedCornerShape(16.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                LyricsImageCard(
                                                    currentSong = currentSong,
                                                    selectedLines = sortedLines,
                                                    options = shareOptions.copy(
                                                        format = LyricsShareFormat.IMAGE,
                                                        aspectRatio = LyricsShareAspectRatio.STORY_9_16
                                                    ),
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Image,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = "Image",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Text(
                                                    text = "Static lyric card",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            ShareSheetStep.CUSTOMIZE -> {
                                val availableSeasonalThemes = remember { ShareSeasonalTheme.availableThemes() }
                                val activeSeasonalTheme = remember(shareOptions.seasonalThemeId) {
                                    ShareSeasonalTheme.fromId(shareOptions.seasonalThemeId)
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    // Centered Large Live Preview
                                    val previewAspect = if (isVideoMode) {
                                        9f / 16f
                                    } else {
                                        when (shareOptions.aspectRatio) {
                                            LyricsShareAspectRatio.SQUARE_1_1 -> 1f
                                            LyricsShareAspectRatio.PORTRAIT_4_5 -> 4f / 5f
                                            LyricsShareAspectRatio.STORY_9_16 -> 9f / 16f
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .height(246.dp)
                                            .aspectRatio(previewAspect)
                                            .clip(RoundedCornerShape(18.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isVideoMode) {
                                            LyricsVideoCard(
                                                currentSong = currentSong,
                                                selectedLines = selectedLines,
                                                allLyrics = allLyrics,
                                                options = shareOptions,
                                                canvasArtwork = canvasArtwork,
                                                isPreviewActive = !isExportingVideo && !isClosing,
                                                forcedBackdrop = userBackdropOverride,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            LyricsImageCard(
                                                currentSong = currentSong,
                                                selectedLines = selectedLines.sortedBy { it.startTimeMs },
                                                options = shareOptions,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }

                                    // Material 3 Expressive Customization Controls
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            if (isVideoMode) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val can4k = remember {
                                                        LyricsVideoExporter.VideoEncoderCapabilities.is4kSupported(LyricsShareAspectRatio.STORY_9_16)
                                                    }
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        LyricsVideoQuality.entries.forEach { quality ->
                                                            val checked = shareOptions.videoQuality == quality
                                                            val enabled = quality == LyricsVideoQuality.FHD_1080P || can4k
                                                            val interactionSource = remember { MutableInteractionSource() }
                                                            Button(
                                                                onClick = {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    shareOptions = shareOptions.copy(videoQuality = quality)
                                                                },
                                                                enabled = enabled,
                                                                interactionSource = interactionSource,
                                                                modifier = Modifier.height(36.dp),
                                                                shapes = ExpressiveButtonTokens.shapes(),
                                                                colors = ButtonDefaults.buttonColors(
                                                                    containerColor = if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                                    contentColor = if (checked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                                                                ),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                                                            ) {
                                                                Text(
                                                                    text = quality.label,
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    LyricsShareAspectRatio.entries.forEach { ratio ->
                                                        val checked = shareOptions.aspectRatio == ratio
                                                        val interactionSource = remember { MutableInteractionSource() }
                                                        Button(
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                shareOptions = shareOptions.copy(aspectRatio = ratio)
                                                            },
                                                            interactionSource = interactionSource,
                                                            modifier = Modifier.weight(1f).height(36.dp),
                                                            shapes = ExpressiveButtonTokens.shapes(),
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                                contentColor = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                                            ),
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = when (ratio) {
                                                                    LyricsShareAspectRatio.SQUARE_1_1 -> "1:1"
                                                                    LyricsShareAspectRatio.PORTRAIT_4_5 -> "4:5"
                                                                    LyricsShareAspectRatio.STORY_9_16 -> "9:16"
                                                                },
                                                                style = MaterialTheme.typography.labelMedium,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            // Backdrop selector (Fluid / Canvas / Solid) + Art (alignment is automatic)
                                            if (isVideoMode) {
                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Background",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        FilterChip(
                                                            selected = shareOptions.showArtwork,
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                shareOptions = shareOptions.copy(showArtwork = !shareOptions.showArtwork)
                                                            },
                                                            label = { Text("Art", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
                                                            shape = RoundedCornerShape(12.dp),
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        )
                                                    }
                                                    val isSolid = shareOptions.theme == LyricsShareTheme.STATIC
                                                    LazyRow(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        item(key = "bg_fluid", contentType = "bg_chip") {
                                                            FilterChip(
                                                                selected = !isSolid && backdropChoice == ShareBackdropSource.FLUID,
                                                                onClick = {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    userBackdropOverride = ShareBackdropSource.FLUID
                                                                    shareOptions = shareOptions.copy(theme = LyricsShareTheme.FLUID)
                                                                },
                                                                leadingIcon = {
                                                                    Icon(
                                                                        imageVector = Icons.Rounded.AutoAwesome,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                },
                                                                label = { Text("Fluid", maxLines = 1) },
                                                                modifier = Modifier.minimumInteractiveComponentSize()
                                                            )
                                                        }
                                                        if (hasCanvasArtwork) {
                                                            item(key = "bg_canvas", contentType = "bg_chip") {
                                                                FilterChip(
                                                                    selected = !isSolid && backdropChoice == ShareBackdropSource.CANVAS,
                                                                    onClick = {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                        userBackdropOverride = ShareBackdropSource.CANVAS
                                                                        shareOptions = shareOptions.copy(theme = LyricsShareTheme.FLUID)
                                                                    },
                                                                    leadingIcon = {
                                                                        Icon(
                                                                            imageVector = Icons.Default.Movie,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.size(16.dp)
                                                                        )
                                                                    },
                                                                    label = { Text("Canvas", maxLines = 1) },
                                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                                )
                                                            }
                                                        }
                                                        item(key = "bg_solid", contentType = "bg_chip") {
                                                            FilterChip(
                                                                selected = isSolid,
                                                                onClick = {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    shareOptions = shareOptions.copy(theme = LyricsShareTheme.STATIC)
                                                                },
                                                                label = { Text("Solid", maxLines = 1) },
                                                                modifier = Modifier.minimumInteractiveComponentSize()
                                                            )
                                                        }
                                                    }

                                                    // Real-time Brightness & Dual-Kawase Blur sliders for Canvas
                                                    AnimatedVisibility(
                                                        visible = isCanvasBackdropActive,
                                                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                                                            expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                                            shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec())
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(16.dp),
                                                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Text(
                                                                        text = "Brightness",
                                                                        style = MaterialTheme.typography.labelMedium,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                    )
                                                                    Text(
                                                                        text = "${(shareOptions.videoBrightness * 100f).roundToInt()}%",
                                                                        style = MaterialTheme.typography.labelMedium,
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                                Slider(
                                                                    value = shareOptions.videoBrightness,
                                                                    onValueChange = { v ->
                                                                        shareOptions = shareOptions.copy(
                                                                            videoBrightness = v.coerceIn(
                                                                                ShareVideoBackgroundPolicy.MIN_VIDEO_BRIGHTNESS,
                                                                                ShareVideoBackgroundPolicy.MAX_VIDEO_BRIGHTNESS
                                                                            )
                                                                        )
                                                                    },
                                                                    onValueChangeFinished = {
                                                                        sharePrefs.edit()
                                                                            .putFloat("share_lyrics_video_brightness", shareOptions.videoBrightness)
                                                                            .apply()
                                                                    },
                                                                    valueRange = ShareVideoBackgroundPolicy.MIN_VIDEO_BRIGHTNESS..ShareVideoBackgroundPolicy.MAX_VIDEO_BRIGHTNESS,
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )

                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Text(
                                                                        text = "Blur",
                                                                        style = MaterialTheme.typography.labelMedium,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                    )
                                                                    Text(
                                                                        text = "${(shareOptions.videoBlur * 100f).roundToInt()}%",
                                                                        style = MaterialTheme.typography.labelMedium,
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                                Slider(
                                                                    value = shareOptions.videoBlur,
                                                                    onValueChange = { v ->
                                                                        shareOptions = shareOptions.copy(videoBlur = v.coerceIn(0f, 1f))
                                                                    },
                                                                    onValueChangeFinished = {
                                                                        sharePrefs.edit()
                                                                            .putFloat("share_lyrics_video_blur", shareOptions.videoBlur)
                                                                            .apply()
                                                                    },
                                                                    valueRange = 0f..1f,
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                // Image Fluid / Solid + Art (alignment is automatic via singer logic)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        val isFluid = shareOptions.theme == LyricsShareTheme.FLUID
                                                        FilterChip(
                                                            selected = isFluid,
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                shareOptions = shareOptions.copy(
                                                                    theme = if (isFluid) LyricsShareTheme.STATIC else LyricsShareTheme.FLUID
                                                                )
                                                            },
                                                            label = { Text(if (isFluid) "Fluid" else "Solid", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
                                                            shape = RoundedCornerShape(12.dp),
                                                            modifier = Modifier.height(34.dp)
                                                        )
                                                        FilterChip(
                                                            selected = shareOptions.showArtwork,
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                shareOptions = shareOptions.copy(showArtwork = !shareOptions.showArtwork)
                                                            },
                                                            label = { Text("Art", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
                                                            shape = RoundedCornerShape(12.dp),
                                                            modifier = Modifier.height(34.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            // App Font Picker (standard + all user-imported custom fonts from FontManager)
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = "Font",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                LazyRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    items(
                                                        items = FontManager.STANDARD_FONT_OPTIONS,
                                                        key = { it.key },
                                                        contentType = { "std_font" }
                                                    ) { opt ->
                                                        val selected = shareOptions.fontKey == opt.key
                                                        val previewFamily = remember(context, opt.key) {
                                                            FontManager.getFontFamilyForKey(context, opt.key)
                                                        }
                                                        FilterChip(
                                                            selected = selected,
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                sharePrefs.edit().putString("share_lyrics_font_key", opt.key).apply()
                                                                shareOptions = shareOptions.copy(fontKey = opt.key)
                                                            },
                                                            label = {
                                                                Text(
                                                                    text = opt.title,
                                                                    fontFamily = previewFamily,
                                                                    maxLines = 1
                                                                )
                                                            },
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        )
                                                    }
                                                    items(
                                                        items = customFonts,
                                                        key = { "custom_${it.id}" },
                                                        contentType = { "custom_font" }
                                                    ) { custom ->
                                                        val key = "custom_${custom.id}"
                                                        val selected = shareOptions.fontKey == key
                                                        val previewFamily = remember(context, key) {
                                                            FontManager.getFontFamilyForKey(context, key)
                                                        }
                                                        FilterChip(
                                                            selected = selected,
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                sharePrefs.edit().putString("share_lyrics_font_key", key).apply()
                                                                shareOptions = shareOptions.copy(fontKey = key)
                                                            },
                                                            label = {
                                                                Text(
                                                                    text = custom.displayName,
                                                                    fontFamily = previewFamily,
                                                                    maxLines = 1
                                                                )
                                                            },
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        )
                                                    }
                                                    item(key = "import_font", contentType = "import_font") {
                                                        OutlinedButton(
                                                            onClick = {
                                                                fontImportLauncher.launch(
                                                                    arrayOf(
                                                                        "font/*",
                                                                        "font/ttf",
                                                                        "font/otf",
                                                                        "application/x-font-ttf",
                                                                        "application/x-font-otf",
                                                                        "application/octet-stream",
                                                                        "*/*"
                                                                    )
                                                                )
                                                            },
                                                            shapes = ExpressiveButtonTokens.shapes(),
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Add,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Import", maxLines = 1)
                                                        }
                                                    }
                                                }
                                            }

                                            // Date-gated Seasonal Theme toggle & optional greeting (M3 Expressive on new controls only)
                                            if (isVideoMode && availableSeasonalThemes.isNotEmpty()) {
                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        availableSeasonalThemes.forEach { seasonal ->
                                                            val checked = shareOptions.seasonalThemeId == seasonal.id
                                                            ToggleButton(
                                                                checked = checked,
                                                                onCheckedChange = { enabled ->
                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    shareOptions = shareOptions.copy(
                                                                        seasonalThemeId = if (enabled) seasonal.id else ShareSeasonalTheme.None.id
                                                                    )
                                                                },
                                                                modifier = Modifier.minimumInteractiveComponentSize()
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.AcUnit,
                                                                    contentDescription = null,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                                Spacer(Modifier.width(6.dp))
                                                                Text(
                                                                    text = seasonal.label,
                                                                    style = MaterialTheme.typography.labelMedium,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            }
                                                        }
                                                    }

                                                    AnimatedVisibility(
                                                        visible = activeSeasonalTheme != ShareSeasonalTheme.None &&
                                                            activeSeasonalTheme.greetingPlaceholder != null,
                                                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                                                            expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                                            shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec())
                                                    ) {
                                                        OutlinedTextField(
                                                            value = shareOptions.greetingText,
                                                            onValueChange = { raw ->
                                                                shareOptions = shareOptions.copy(greetingText = raw.take(40))
                                                            },
                                                            placeholder = {
                                                                Text(activeSeasonalTheme.greetingPlaceholder ?: "")
                                                            },
                                                            label = { Text("Greeting (optional)") },
                                                            singleLine = true,
                                                            shape = RoundedCornerShape(16.dp),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Action Buttons: Share / Copy Text / Story
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Button(
                                            onClick = {
                                                if (isVideoMode) {
                                                    launchVideoShare(shareOptions, false)
                                                } else {
                                                    coroutineScope.launch {
                                                        try {
                                                            isExportingImage = true
                                                            val bitmap = ComposeToImage.createLyricsImage(
                                                                context = context,
                                                                song = currentSong,
                                                                lyrics = selectedLines.sortedBy { it.startTimeMs },
                                                                options = shareOptions
                                                            )
                                                            val uri = ComposeToImage.saveBitmapAsFile(
                                                                context = context,
                                                                bitmap = bitmap,
                                                                fileName = "SpatialFlow_Lyrics_${System.currentTimeMillis()}"
                                                            )
                                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                                type = "image/png"
                                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            }
                                                            context.startActivity(Intent.createChooser(shareIntent, "Share Lyrics Card"))
                                                            dismissAnimated()
                                                        } catch (e: Exception) {
                                                            SnackbarController.showMessage("Failed to generate image: ${e.message}")
                                                        } finally {
                                                            isExportingImage = false
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = !isExportingImage && !isExportingVideo && selectedLines.isNotEmpty(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp),
                                            shapes = ExpressiveButtonTokens.shapes()) {
                                            if (isExportingImage) {
                                                LoadingIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                                            } else {
                                                Icon(if (isVideoMode) Icons.Default.Movie else Icons.Default.Share, null, modifier = Modifier.size(20.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = if (isVideoMode) "Share Lyrics Video" else "Share Lyrics Card",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 16.sp
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val lyricsText = selectedLines.sortedBy { it.startTimeMs }.joinToString("\n") { it.content }
                                                    val fullText = "\"$lyricsText\"\n— ${currentSong?.title} by ${currentSong?.artist}"
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("Lyrics", fullText))
                                                    SnackbarController.showMessage("Lyrics copied to clipboard!")
                                                    dismissAnimated()
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp),
                                                shapes = ExpressiveButtonTokens.shapes()) {
                                                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Copy Text", fontWeight = FontWeight.SemiBold)
                                            }

                                            FilledTonalButton(
                                                onClick = {
                                                    if (isVideoMode) {
                                                        launchVideoShare(shareOptions.copy(aspectRatio = LyricsShareAspectRatio.STORY_9_16), true)
                                                    } else {
                                                        coroutineScope.launch {
                                                            try {
                                                                isExportingImage = true
                                                                val bitmap = ComposeToImage.createLyricsImage(
                                                                    context = context,
                                                                    song = currentSong,
                                                                    lyrics = selectedLines.sortedBy { it.startTimeMs },
                                                                    options = shareOptions.copy(aspectRatio = LyricsShareAspectRatio.STORY_9_16)
                                                                )
                                                                val uri = ComposeToImage.saveBitmapAsFile(
                                                                    context = context,
                                                                    bitmap = bitmap,
                                                                    fileName = "SpatialFlow_Lyrics_Story_${System.currentTimeMillis()}"
                                                                )
                                                                val igIntent = Intent("com.instagram.share.ADD_TO_STORY").apply {
                                                                    setDataAndType(uri, "image/png")
                                                                    setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                    setPackage("com.instagram.android")
                                                                }
                                                                try {
                                                                    context.startActivity(igIntent)
                                                                } catch (_: Exception) {
                                                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                                        type = "image/png"
                                                                        putExtra(Intent.EXTRA_STREAM, uri)
                                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                    }
                                                                    context.startActivity(Intent.createChooser(shareIntent, "Share to Story"))
                                                                }
                                                                dismissAnimated()
                                                            } catch (e: Exception) {
                                                                SnackbarController.showMessage("Failed: ${e.message}")
                                                            } finally {
                                                                isExportingImage = false
                                                            }
                                                        }
                                                    }
                                                },
                                                enabled = !isExportingImage && !isExportingVideo && selectedLines.isNotEmpty(),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp),
                                                shapes = ExpressiveButtonTokens.shapes()) {
                                                Icon(painterResource(R.drawable.ic_instagram), null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Story", fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Share Flight overlay (draws on top of whole window during swoop)
            ShareFlight(session)

            if (isExportingVideo) {
                LyricsVideoExportDialog(
                    progress = videoExportProgress,
                    stageText = videoExportStage,
                    options = shareOptions,
                    onCancel = {
                        videoExportJob?.cancel()
                        isExportingVideo = false
                    }
                )
            }

            audioErrorMessage?.let { errMsg ->
                LyricsAudioErrorDialog(
                    message = errMsg,
                    onRetry = {
                        val retry = pendingRetryExport
                        audioErrorMessage = null
                        pendingRetryExport = null
                        if (retry != null) {
                            launchVideoShare(retry.first, retry.second)
                        }
                    },
                    onDismiss = {
                        audioErrorMessage = null
                        pendingRetryExport = null
                    }
                )
            }
        }
    }
}

private enum class ShareSheetStep { PICK_LYRICS, CHOOSE_FORMAT, CUSTOMIZE }

/** Configures Dialog window to match activity window bounds exactly */
@Composable
private fun EdgeToEdgeDialogWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.run {
            setWindowAnimations(0)
            @Suppress("DEPRECATION")
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setDimAmount(0f)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            @Suppress("DEPRECATION")
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            @Suppress("DEPRECATION")
            statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 28) {
                attributes = attributes.also {
                    it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT >= 30) {
                attributes = attributes.also { it.fitInsetsTypes = 0 }
            }
        }
    }
}
