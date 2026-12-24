@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.library.recap.story

import android.content.Intent
import android.provider.Settings
import android.util.LruCache
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.library.recap.story.audio.RecapAudioSyncEffect
import com.codetrio.spatialflow.ui.library.recap.story.audio.resolveRecapSnippetUri
import com.codetrio.spatialflow.ui.library.recap.story.components.LocalRecapWorkingUrls
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapExitMotion
import com.codetrio.spatialflow.ui.library.recap.story.components.RECAP_TILE_ART_PX
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapExitAnchors
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapWordClock
import com.codetrio.spatialflow.ui.library.recap.story.components.SharedGiantWordBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.components.buildRecapArtworkCandidates
import com.codetrio.spatialflow.ui.library.recap.story.data.FakeListeningRepository
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRepository
import com.codetrio.spatialflow.ui.library.recap.story.export.RecapMediaExporter
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotionBlurConfig
import com.codetrio.spatialflow.ui.library.recap.story.scenes.RecapStoryStage
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapCaptionFont
import com.codetrio.spatialflow.ui.library.recap.story.timeline.RecapTimeline
import com.codetrio.spatialflow.ui.library.recap.story.viewmodel.MusicRecapEffect
import com.codetrio.spatialflow.ui.library.recap.story.viewmodel.MusicRecapViewModel
import com.codetrio.spatialflow.ui.player.ExpressiveMediaExportDialog
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Full-bleed edge-to-edge 9:16 story-style Music Recap with text-only exit
 * (zero full-screen dark veil dimming Library/tabs/bottom nav bar) and full 60/120 fps
 * phase-deferred rendering across all 13 scenes.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun MusicRecapScreen(
    repository: ListeningRepository = remember { FakeListeningRepository() },
    year: Int = remember { Calendar.getInstance().get(Calendar.YEAR) },
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialData: ListeningRecapData? = null,
    playbackDataSourceFactory: DataSource.Factory? = null,
    exitAnchors: RecapExitAnchors? = null,
    onCovered: () -> Unit = {},
    onReturned: () -> Unit = {},
    onCreatePlaylist: (() -> Unit)? = null,
    recapViewModel: MusicRecapViewModel = viewModel()
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val uiState by recapViewModel.uiState.collectAsStateWithLifecycle()
    val timeline = remember { RecapTimeline() }

    // Keep the device display awake while watching the recap story (works in both Dialog & Activity hosts).
    DisposableEffect(view) {
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        val prevKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = true
        dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            view.keepScreenOn = prevKeepScreenOn
            dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    DisposableEffect(reducedMotion) {
        val prev = RecapMotionBlurConfig.enabled
        RecapMotionBlurConfig.enabled = !reducedMotion
        onDispose { RecapMotionBlurConfig.enabled = prev }
    }

    var offscreenHost by remember { mutableStateOf<FrameLayout?>(null) }
    var activeExportJob by remember { mutableStateOf<Job?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var workingUrls by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val rootHeightPx = remember { floatArrayOf(1f) }

    // Exit animation state (ZERO overhead while !isExiting — exit layers are unmounted!)
    var isExiting by remember { mutableStateOf(false) }
    var exitStartColor by remember { mutableStateOf(Color(0xFF1F1F23)) }
    var exitWordStartColor by remember { mutableStateOf(Color.White.copy(alpha = 0.12f)) }
    var exitWordFromDeg by remember { mutableFloatStateOf(0f) }
    var exitWordFromX by remember { mutableFloatStateOf(0.50f) }
    var exitWordWasVisible by remember { mutableStateOf(false) }
    val exitProgress = remember { Animatable(0f) }
    val chromeAlpha = remember { Animatable(1f) }
    val headerFoldAlpha = remember { Animatable(1f) }

    fun triggerRecapExit() {
        if (isExiting) return
        isExiting = true
        dragOffsetY = 0f
        activeExportJob?.cancel()
        activeExportJob = null
        val scene = timeline.currentScene
        val p = uiState.palette
        exitStartColor = when (scene) {
            RecapScene.TumbleIntro, RecapScene.MontageShrink, RecapScene.TitleRing -> p.intro.bottomBg
            RecapScene.AlbumWall -> p.dark.topBg
            RecapScene.OutlineFramePip -> p.albumShowcase.bottomBg
            RecapScene.StatementRipple, RecapScene.SupportingStat, RecapScene.TopTrackCards -> p.tracks.bottomBg
            RecapScene.CrewIntro, RecapScene.ArtistMarqueeCrew -> p.crew.bottomBg
            RecapScene.ArtistLegendMarquee -> p.topArtist.bottomBg
            RecapScene.BlobClusterDissolve -> p.cluster.bottomBg
            RecapScene.FinalShareCard -> p.finalScene.bottomBg
        }
        val openerSeg = if (scene == RecapScene.TumbleIntro) {
            RecapMotion.easedSegment(timeline.positionMs, 140L, 1_350L, RecapMotion.HeadingSlideEasing)
        } else {
            1f
        }
    // Text-only return aligned to the 90° / 0.86f right-edge column
        exitWordWasVisible = scene == RecapScene.TumbleIntro || scene == RecapScene.FinalShareCard
        exitWordFromDeg = if (scene == RecapScene.TumbleIntro) RecapMotion.lerp(90f, 0f, openerSeg) else 0f
        exitWordFromX = if (scene == RecapScene.TumbleIntro) {
            RecapMotion.lerp(RecapExitMotion.PAGE_COLUMN_CENTER_X, 0.50f, openerSeg)
        } else {
            0.50f
        }
        exitWordStartColor = when (scene) {
            RecapScene.TumbleIntro -> p.tracks.ringInk.copy(alpha = 0.13f)
            RecapScene.FinalShareCard -> p.finalScene.ringInk.copy(alpha = 0.085f)
            else -> p.intro.ringInk.copy(alpha = 0.08f)
        }

        scope.launch {
            val durScale = if (reducedMotion) 0.25f else 1f
            coroutineScope {
                launch {
                    exitProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = (RecapExitMotion.EXIT_DURATION_MS * durScale).toInt().coerceAtLeast(180),
                            easing = LinearEasing
                        )
                    )
                }
                launch {
                    chromeAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = (RecapExitMotion.CHROME_FADE_MS * durScale).toInt().coerceAtLeast(120),
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            }
            // 2-frame handshake: restore Hub underneath, wait 2 frames, dissolve header box only
            onReturned()
            withFrameNanos { }
            withFrameNanos { }
            headerFoldAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = (RecapExitMotion.BACKDROP_FADE_MS * durScale).toInt().coerceAtLeast(90),
                    easing = LinearEasing
                )
            )
            onDismiss()
        }
    }

    // Seed initialData synchronously before frame 0 so ZERO loader flashes on open
    remember(initialData) {
        if (initialData != null) recapViewModel.seedInitialData(initialData)
        true
    }

    LaunchedEffect(repository, year) {
        recapViewModel.loadFromRepository(
            repository = repository,
            context = context,
            year = year,
            useReferenceColorsWhenSample = true,
            skipLoadingSpinner = initialData != null
        )
    }

    // Combined single LaunchedEffect(Unit): notify Hub after frame 0 + collect ViewModel effects
    LaunchedEffect(Unit) {
        launch {
            withFrameNanos { }
            onCovered()
        }
        recapViewModel.effects.collect { effect ->
            when (effect) {
                is MusicRecapEffect.ShowMessage -> SnackbarController.showMessage(effect.message)
                MusicRecapEffect.Dismiss -> triggerRecapExit()
            }
        }
    }

    // Bounded artwork URL probe skipping already-cached 480 px memory hits
    val artworkSignature = remember(uiState.data) {
        uiState.data?.let { d ->
            (d.galleryPool + d.topArtists.map { it.artwork } + d.topTracks.map { it.artwork } + d.topAlbums.map { it.artwork })
                .distinctBy { it.id }
                .map { "${it.id}|${it.url}|${it.fallbackUrl}" }
        }
    }
    LaunchedEffect(artworkSignature) {
        val data = uiState.data ?: return@LaunchedEffect
        val loader = context.imageLoader
        val memCache = loader.memoryCache
        val artworks = (data.galleryPool + data.topArtists.map { it.artwork } + data.topTracks.map { it.artwork } + data.topAlbums.map { it.artwork })
            .distinctBy { it.id }
        val resolved = withContext(Dispatchers.IO) {
            val semaphore = Semaphore(3)
            val map = ConcurrentHashMap<String, String>()
            coroutineScope {
                artworks.map { art ->
                    async {
                        semaphore.withPermit {
                            for (url in buildRecapArtworkCandidates(art)) {
                                val memKey = MemoryCache.Key("recap_art_${RECAP_TILE_ART_PX}_$url")
                                val alreadyCached = memCache?.get(memKey) != null
                                val ok = alreadyCached || runCatching {
                                    val req = ImageRequest.Builder(context)
                                        .data(url)
                                        .memoryCacheKey(memKey)
                                        .diskCacheKey("recap_art_$url")
                                        .size(RECAP_TILE_ART_PX, RECAP_TILE_ART_PX)
                                        .precision(Precision.INEXACT)
                                        .allowHardware(true)
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .build()
                                    loader.execute(req).drawable != null
                                }.getOrDefault(false)
                                if (ok) {
                                    map[art.id] = url
                                    art.url?.let { map.putIfAbsent(it, url) }
                                    art.fallbackUrl?.let { map.putIfAbsent(it, url) }
                                    break
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            map.toMap()
        }
        workingUrls = resolved
    }

    // Derived discrete scene snapshots — stops per-frame Composition of MusicRecapScreen
    val currentScene by remember(timeline) { derivedStateOf { timeline.currentScene } }
    val currentSceneIndex by remember(timeline) { derivedStateOf { timeline.currentSceneIndex } }
    val isCompleted by remember(timeline) { derivedStateOf { timeline.isCompleted } }
    val isHeld by remember(timeline) { derivedStateOf { timeline.isHeld } }
    val onFinalScene by remember(timeline) { derivedStateOf { timeline.currentScene == RecapScene.FinalShareCard } }

    LaunchedEffect(uiState.isLoading, uiState.isExporting, isExiting, reducedMotion) {
        if (uiState.isLoading || uiState.isExporting || isExiting) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val deltaMs = (nanos - lastNanos) / 1_000_000L
                    if (!timeline.isHeld && !timeline.isCompleted) {
                        timeline.tick(if (reducedMotion) deltaMs * 2L else deltaMs)
                    }
                }
                lastNanos = nanos
            }
        }
    }

    BackHandler(enabled = !uiState.isExporting && !isExiting) {
        triggerRecapExit()
    }

    val activeAudioUri = if (isExiting) null else uiState.data?.let { data ->
        resolveRecapSnippetUri(currentScene, data)
    }
    RecapAudioSyncEffect(
        audioUri = activeAudioUri,
        dataSourceFactory = playbackDataSourceFactory,
        isHeld = isHeld || uiState.isExporting,
        isMuted = uiState.isMuted,
        fadeOutMs = if (isExiting) RecapExitMotion.AUDIO_STOP_MS else RecapMotion.AUDIO_FADE_OUT_MS,
        initialDelayMs = 180L
    )

    val expressiveMotion = if (reducedMotion) MotionScheme.standard() else MotionScheme.expressive()
    val isWideScreen = (configuration.screenWidthDp.toFloat() / configuration.screenHeightDp.coerceAtLeast(1)) >
        (9f / 16f + 0.04f)
    val fallbackHeaderBottomPx = with(density) { 328.dp.toPx() }
    val fallbackCornerPx = with(density) { 32.dp.toPx() }

    MaterialExpressiveTheme(motionScheme = expressiveMotion) {
        // Outer Box is TRANSPARENT during exit — ZERO dark veil dimming Library, tabs, or bottom nav!
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { rootHeightPx[0] = it.height.toFloat().coerceAtLeast(1f) }
                .background(if (isExiting) Color.Transparent else Color(0xFF0A0A0A))
                .graphicsLayer {
                    if (!isExiting) {
                        val dismissFrac = (dragOffsetY / 720f).coerceIn(0f, 1f)
                        val s = 1f - dismissFrac * 0.10f
                        scaleX = s
                        scaleY = s
                        translationY = dragOffsetY * 0.72f
                    }
                }
        ) {
            AndroidView(
                factory = { ctx -> FrameLayout(ctx).also { offscreenHost = it } },
                modifier = Modifier
                    .size(1.dp)
                    .graphicsLayer { alpha = 0f }
            )

            val data = uiState.data ?: initialData
            if (data != null) {
                val targetHeaderTop = exitAnchors?.headerTopPx ?: 0f
                val targetHeaderBottom = exitAnchors?.headerBottomPx ?: (targetHeaderTop + fallbackHeaderBottomPx)
                val targetCornerPx = exitAnchors?.headerCornerPx ?: fallbackCornerPx
                val targetHeaderTint = exitAnchors?.headerTint ?: Color(0xFF1F1F23)
                val targetWordColor = exitAnchors?.wordColor ?: Color.White.copy(alpha = 0.10f)

                val stageBoundsModifier = if (isWideScreen && !isExiting) {
                    Modifier.fillMaxHeight().aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                } else {
                    Modifier.fillMaxSize()
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(timeline, uiState.isExporting, isExiting) {
                            if (uiState.isExporting || isExiting) return@pointerInput
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetY > 190f) triggerRecapExit() else dragOffsetY = 0f
                                },
                                onDragCancel = { dragOffsetY = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = stageBoundsModifier
                            .graphicsLayer {
                                if (isExiting) {
                                    val hc = RecapExitMotion.headerClip(exitProgress.value)
                                    val h = size.height.coerceAtLeast(1f)
                                    val top = RecapMotion.lerp(0f, targetHeaderTop.coerceIn(0f, h - 1f), hc)
                                    val bottom = RecapMotion.lerp(h, targetHeaderBottom.coerceIn(top + 1f, h), hc)
                                    val r = targetCornerPx * hc
                                    clip = hc > 0.001f
                                    shape = cachedExitFoldShape(top, bottom, r)
                                    alpha = headerFoldAlpha.value
                                }
                            }
                            .pointerInput(timeline, uiState.isExporting, isExiting) {
                                if (uiState.isExporting || isExiting) return@pointerInput
                                detectTapGestures(
                                    onPress = {
                                        timeline.setHold(true)
                                        tryAwaitRelease()
                                        timeline.setHold(false)
                                    },
                                    onTap = { offset ->
                                        if (offset.x < size.width * 0.30f) {
                                            timeline.stepBackward()
                                        } else {
                                            timeline.stepForward()
                                        }
                                    }
                                )
                            }
                    ) {
                        // Text-only returning Hub header color plane + rotating "SPATIALFLOW" column
                        if (isExiting) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(lerp(exitStartColor, targetHeaderTint, RecapExitMotion.homeColor(exitProgress.value)))
                            )
                            SharedGiantWordBackdrop(
                                word = "SPATIALFLOW",
                                seconds = { RecapWordClock.secondsNow() },
                                color = {
                                    lerp(exitWordStartColor, targetWordColor, RecapExitMotion.homeColor(exitProgress.value))
                                },
                                rotationDeg = { RecapExitMotion.wordRotationDeg(exitProgress.value, exitWordFromDeg) },
                                centerXFrac = { RecapExitMotion.wordCenterX(exitProgress.value, exitWordFromX) },
                                centerYFrac = {
                                    val hc = RecapExitMotion.headerClip(exitProgress.value)
                                    val h = rootHeightPx[0]
                                    val foldedTop = RecapMotion.lerp(0f, targetHeaderTop.coerceIn(0f, h - 1f), hc)
                                    val foldedBottom = RecapMotion.lerp(h, targetHeaderBottom.coerceIn(foldedTop + 1f, h), hc)
                                    (foldedTop + foldedBottom) * 0.50f / h
                                },
                                rowHalfCount = 4,
                                rowFill = { idx ->
                                    val e = exitProgress.value
                                    if (idx == 0) {
                                        RecapExitMotion.centerRowFill(e, exitWordWasVisible)
                                    } else {
                                        if (exitWordWasVisible) RecapExitMotion.outerRowFill(e) else 0f
                                    }
                                },
                                fontFamily = GoogleSansFlexRecapWide,
                                fontSizeDp = 154f,
                                speedDpPerSec = 26f
                            )
                        }

                        CompositionLocalProvider(LocalRecapWorkingUrls provides workingUrls) {
                            RecapStoryStage(
                                data = data,
                                palette = uiState.palette,
                                timeMs = { timeline.positionMs },
                                isExporting = false,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (isExiting) {
                                            alpha = RecapExitMotion.sceneAlpha(exitProgress.value)
                                        }
                                    }
                            )
                        }

                        val holdChromeAlpha = if (isHeld) 0.45f else 1f
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .displayCutoutPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .graphicsLayer { alpha = holdChromeAlpha * chromeAlpha.value }
                        ) {
                            StoryProgressSegments(
                                scenes = timeline.scenes,
                                segmentProgress = { scene -> timeline.segmentProgress(scene) },
                                currentSceneIndex = currentSceneIndex
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCompleted) {
                                    FilledTonalIconButton(
                                        onClick = { timeline.restart() },
                                        shapes = IconButtonDefaults.shapes(
                                            shape = CircleShape,
                                            pressedShape = RoundedCornerShape(10.dp)
                                        ),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Replay recap")
                                    }
                                    Spacer(Modifier.width(4.dp))
                                }
                                FilledTonalIconButton(
                                    enabled = !uiState.isExporting && !isExiting,
                                    onClick = {
                                        val host = offscreenHost ?: run {
                                            recapViewModel.notifyMessage("Save failed: renderer not ready")
                                            return@FilledTonalIconButton
                                        }
                                        val scene = timeline.currentScene
                                        val captureMs = timeline.positionMs
                                        activeExportJob?.cancel()
                                        activeExportJob = scope.launch {
                                            recapViewModel.updateExportState(
                                                exporting = true,
                                                progress = 0.05f,
                                                label = "Saving slide ${scene.index + 1}...",
                                                subtitle = "1080×1920 • PNG"
                                            )
                                            try {
                                                RecapMediaExporter.exportSlidePng(
                                                    context = context,
                                                    offscreenHost = host,
                                                    data = data,
                                                    palette = uiState.palette,
                                                    scene = scene,
                                                    captureTimeMs = captureMs,
                                                    workingUrls = workingUrls,
                                                    onProgress = { p, stage ->
                                                        recapViewModel.updateExportState(
                                                            exporting = true,
                                                            progress = p,
                                                            label = stage,
                                                            subtitle = "1080×1920 • PNG"
                                                        )
                                                    }
                                                )
                                                recapViewModel.updateExportState(false)
                                                recapViewModel.notifyMessage("Saved slide ${scene.index + 1} to Pictures/SpatialFlow")
                                            } catch (_: CancellationException) {
                                                recapViewModel.updateExportState(false)
                                            } catch (err: Exception) {
                                                recapViewModel.updateExportState(false)
                                                recapViewModel.notifyMessage("Save failed: ${err.message}")
                                            } finally {
                                                activeExportJob = null
                                            }
                                        }
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(10.dp)
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Save slide to gallery"
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                FilledTonalIconButton(
                                    onClick = { recapViewModel.toggleMute() },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(10.dp)
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isMuted) Icons.AutoMirrored.Filled.VolumeOff
                                        else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = if (uiState.isMuted) "Unmute audio" else "Mute audio"
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                FilledTonalIconButton(
                                    onClick = { triggerRecapExit() },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(10.dp)
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close recap")
                                }
                            }
                        }

                        if (onFinalScene && !uiState.isExporting && !isExiting) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val host = offscreenHost ?: return@Button
                                        activeExportJob?.cancel()
                                        activeExportJob = scope.launch {
                                            recapViewModel.updateExportState(
                                                exporting = true,
                                                progress = 0.05f,
                                                label = "Preparing card...",
                                                subtitle = "1080×1920 • 9:16 • PNG"
                                            )
                                            try {
                                                val uri = RecapMediaExporter.exportFinalCardPng(
                                                    context = context,
                                                    offscreenHost = host,
                                                    data = data,
                                                    palette = uiState.palette,
                                                    workingUrls = workingUrls,
                                                    onProgress = { p, stage ->
                                                        recapViewModel.updateExportState(
                                                            exporting = true,
                                                            progress = p,
                                                            label = stage,
                                                            subtitle = "1080×1920 • 9:16 • PNG"
                                                        )
                                                    }
                                                )
                                                recapViewModel.updateExportState(false)
                                                shareUri(context, uri, "image/png", "Share Music Recap Card")
                                            } catch (_: CancellationException) {
                                                recapViewModel.updateExportState(false)
                                            } catch (err: Exception) {
                                                recapViewModel.updateExportState(false)
                                                recapViewModel.notifyMessage("PNG export failed: ${err.message}")
                                            } finally {
                                                activeExportJob = null
                                            }
                                        }
                                    },
                                    shapes = ButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(12.dp)
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Share Card",
                                        fontFamily = RecapCaptionFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        val host = offscreenHost ?: return@FilledTonalButton
                                        activeExportJob?.cancel()
                                        activeExportJob = scope.launch {
                                            recapViewModel.updateExportState(
                                                exporting = true,
                                                progress = 0f,
                                                label = "Preparing video...",
                                                subtitle = "1080p • 9:16 • 60 fps"
                                            )
                                            try {
                                                val uri = RecapMediaExporter.exportRecapMp4(
                                                    context = context,
                                                    offscreenHost = host,
                                                    data = data,
                                                    palette = uiState.palette,
                                                    onProgress = { p ->
                                                        val stage = if (p >= 0.96f) "Finalizing MP4..." else "Rendering video..."
                                                        recapViewModel.updateExportState(
                                                            exporting = true,
                                                            progress = p,
                                                            label = stage,
                                                            subtitle = "1080p • 9:16 • 60 fps"
                                                        )
                                                    }
                                                )
                                                recapViewModel.updateExportState(false)
                                                shareUri(context, uri, "video/mp4", "Share Music Recap Video")
                                            } catch (_: CancellationException) {
                                                recapViewModel.updateExportState(false)
                                            } catch (err: Exception) {
                                                recapViewModel.updateExportState(false)
                                                recapViewModel.notifyMessage("MP4 export failed: ${err.message}")
                                            } finally {
                                                activeExportJob = null
                                            }
                                        }
                                    },
                                    shapes = ButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(12.dp)
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Save MP4",
                                        fontFamily = RecapCaptionFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }

                                if (onCreatePlaylist != null) {
                                    FilledTonalIconButton(
                                        onClick = onCreatePlaylist,
                                        shapes = IconButtonDefaults.shapes(
                                            shape = CircleShape,
                                            pressedShape = RoundedCornerShape(12.dp)
                                        ),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                            contentDescription = "Create playlist from recap"
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.isExporting) {
                            ExpressiveMediaExportDialog(
                                progress = uiState.exportProgress,
                                stageText = uiState.exportLabel,
                                subtitle = uiState.exportSubtitle,
                                onCancel = {
                                    activeExportJob?.cancel()
                                    activeExportJob = null
                                    recapViewModel.updateExportState(false)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private val ExitFoldShapeCache = LruCache<Long, Shape>(64)

private fun cachedExitFoldShape(top: Float, bottom: Float, cornerPx: Float): Shape {
    // Quantize to 2 px steps in a bounded 64-entry LRU cache (zero key collision on 4K displays)
    val qt = (top / 2f).roundToInt().coerceAtLeast(0).toLong()
    val qb = (bottom / 2f).roundToInt().coerceAtLeast(0).toLong()
    val qr = (cornerPx / 2f).roundToInt().coerceAtLeast(0).toLong()
    val key = (qt shl 32) or (qb shl 12) or qr
    synchronized(ExitFoldShapeCache) {
        ExitFoldShapeCache.get(key)?.let { return it }
        val tf = qt.toFloat() * 2f
        val bf = qb.toFloat() * 2f
        val rf = qr.toFloat() * 2f
        return object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                Outline.Rounded(
                    RoundRect(
                        rect = Rect(0f, tf.coerceIn(0f, size.height - 1f), size.width, bf.coerceIn(tf + 1f, size.height)),
                        bottomLeft = CornerRadius(rf),
                        bottomRight = CornerRadius(rf)
                    )
                )
        }.also { ExitFoldShapeCache.put(key, it) }
    }
}

@Composable
private fun StoryProgressSegments(
    scenes: List<RecapScene>,
    segmentProgress: (RecapScene) -> Float,
    currentSceneIndex: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = "Music Recap progress"
                stateDescription = "Scene ${currentSceneIndex + 1} of ${scenes.size}"
                onClick(label = "Next scene") { true }
            },
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        scenes.forEach { scene ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.34f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = segmentProgress(scene).coerceIn(0f, 1f)
                        }
                        .background(Color.White)
                )
            }
        }
    }
}

private fun shareUri(context: android.content.Context, uri: android.net.Uri, mimeType: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, title))
}
