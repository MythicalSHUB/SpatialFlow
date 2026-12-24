@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.library.recap.story

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.explore.resizeCDN
import com.codetrio.spatialflow.ui.library.recap.story.components.MaterialShapeBgAccent
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapExitMotion
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapExitAnchors
import com.codetrio.spatialflow.ui.library.recap.story.components.RecapWordClock
import com.codetrio.spatialflow.ui.library.recap.story.components.SharedGiantWordBackdrop
import com.codetrio.spatialflow.ui.library.recap.story.components.buildRecapArtworkCandidates
import com.codetrio.spatialflow.ui.library.recap.story.components.cachedRecapRoundedShape
import com.codetrio.spatialflow.ui.library.recap.story.data.RecapArtwork
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexDisplay
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexExpressive
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexTitle
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val HUB_PREFETCH_SIZE_PX = 480
private const val HUB_PREFETCH_LIMIT = 8
private const val HUB_HEADER_DP = 328f
private const val HUB_CORNER_DP = 32f

/** Mutable bounds holder updated only on layout changes (zero recomposition). */
private class HubBoundsHolder(
    var rootTopPx: Float = 0f,
    var rootHeightPx: Float = 0f,
    var headerTopPx: Float = 0f,
    var headerBottomPx: Float = 0f
)

/**
 * SpatialFlow Library Recap Hub — styled 100% in Material 3 Expressive with:
 * - Matching `cs.primary` color for BOTH the `SoftBurst` shape and the scrolling `"SPATIALFLOW"` word.
 * - Live swipe-down header expand (`expand: 0f -> 1f`, `32.dp -> 0.dp`, unbroken
 *   `RecapWordClock` at `90°`, `centerX = 0.86f`) opening the 13-scene Story seamlessly.
 * - Zero row blur, zero `hintWords` blur loop, zero `contentIn` bounce, zero `BoxWithConstraints`,
 *   and automatic `LifecycleResumeEffect` clock pause when backgrounded or covered by the Story.
 */
@Composable
fun RecapLibraryHub(
    recap: PlayerSharedViewModel.ListeningRecap,
    selectedTimeRange: PlayerSharedViewModel.RecapTimeRange,
    viewModel: PlayerSharedViewModel,
    nestedScrollConnection: NestedScrollConnection,
    onSelectTimeRange: (PlayerSharedViewModel.RecapTimeRange) -> Unit,
    onOpenRecapStory: (RecapExitAnchors) -> Unit,
    onOpenShareSheet: () -> Unit,
    onNavigateToExplore: () -> Unit,
    storyCovering: Boolean = false
) {
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        motionScheme = MotionScheme.expressive()
    ) {
        val cs = MaterialTheme.colorScheme
        val context = LocalContext.current
        val density = LocalDensity.current
        val configuration = LocalConfiguration.current
        val haptics = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val scrollState = rememberScrollState()

        val heroSong = remember(recap.topSongs) { recap.topSongs.firstOrNull() }
        val topFiveSongs = remember(recap.topSongs) { recap.topSongs.take(5) }
        val cookieShape = remember { MaterialShapes.Cookie9Sided }.toShape()
        val artistAvatarShape = remember { MaterialShapes.Cookie12Sided }.toShape()

        // Single shared clock paused automatically whenever not RESUMED or covered by Story
        var isResumed by remember { mutableStateOf(true) }
        LifecycleResumeEffect(Unit) {
            isResumed = true
            onPauseOrDispose { isResumed = false }
        }
        val wordNanos = remember { mutableLongStateOf(System.nanoTime()) }
        LaunchedEffect(isResumed, storyCovering) {
            if (!isResumed || storyCovering) return@LaunchedEffect
            while (isActive) {
                withFrameNanos { nanos -> wordNanos.longValue = nanos }
            }
        }

        // Lightweight prefetch capped at 8 unique artworks @ 480x480
        LaunchedEffect(recap) {
            val loader = context.imageLoader
            val urls = buildList {
                recap.topSongs.take(6).forEach { song ->
                    val raw = song.thumbnailUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    if (raw != null) {
                        addAll(
                            buildRecapArtworkCandidates(
                                RecapArtwork(id = song.songId, url = raw.resizeCDN(720), fallbackUrl = raw)
                            ).take(1)
                        )
                    }
                }
                recap.topArtists.take(4).forEach { artist ->
                    val raw = (viewModel.getArtistProfileImage(artist.artist) ?: artist.thumbnailUrl)?.trim()
                        ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    if (raw != null) {
                        addAll(
                            buildRecapArtworkCandidates(
                                RecapArtwork(id = artist.artist, url = raw.resizeCDN(720), fallbackUrl = raw)
                            ).take(1)
                        )
                    }
                }
            }.distinct().take(HUB_PREFETCH_LIMIT)

            withContext(Dispatchers.IO) {
                urls.forEach { url ->
                    loader.enqueue(
                        ImageRequest.Builder(context)
                            .data(url)
                            .memoryCacheKey("recap_art_${HUB_PREFETCH_SIZE_PX}_$url")
                            .diskCacheKey("recap_art_$url")
                            .size(HUB_PREFETCH_SIZE_PX, HUB_PREFETCH_SIZE_PX)
                            .precision(Precision.INEXACT)
                            .allowHardware(true)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .build()
                    )
                }
            }
        }

        // #1 song header surface tint (keeps bright readable M3 feel)
        var songAccentColor by remember(cs.primary) { mutableStateOf(cs.primary) }
        LaunchedEffect(heroSong?.thumbnailUrl) {
            val raw = heroSong?.thumbnailUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                ?: return@LaunchedEffect
            val extracted = withContext(Dispatchers.IO) {
                runCatching {
                    val req = ImageRequest.Builder(context)
                        .data(raw.resizeCDN(480))
                        .size(96, 96)
                        .allowHardware(false)
                        .build()
                    val bmp = (context.imageLoader.execute(req).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        ?: return@runCatching null
                    RecapPalette.extractDominantColor(bmp, cs.primary)
                }.getOrNull()
            }
            if (extracted != null) songAccentColor = extracted
        }

        val songHeaderTint = lerp(cs.surfaceContainerHigh, songAccentColor, 0.22f)
        val expandedHeaderTint = lerp(cs.surface, songAccentColor, 0.14f)
        // Exact same bright cs.primary color for BOTH SoftBurst shape and "SPATIALFLOW" text!
        val hubShapeColor = cs.primary.copy(alpha = 0.10f)

        val collapsedH = with(density) { HUB_HEADER_DP.dp.toPx() }
        val cornerPx = with(density) { HUB_CORNER_DP.dp.toPx() }
        val fallbackViewportH = with(density) { configuration.screenHeightDp.dp.toPx() }.coerceAtLeast(collapsedH + 1f)
        val bounds = remember { HubBoundsHolder() }

        var expand by remember { mutableFloatStateOf(0f) }
        var isPulling by remember { mutableStateOf(false) }
        var expandJob by remember { mutableStateOf<Job?>(null) }
        val pullAccum = remember { floatArrayOf(0f) }

        fun currentViewportH(): Float = bounds.rootHeightPx.takeIf { it > collapsedH } ?: fallbackViewportH

        fun snapshotAnchors(): RecapExitAnchors {
            val top = bounds.headerTopPx
            val bottom = if (expand <= 0.01f && bounds.headerBottomPx > top) {
                bounds.headerBottomPx
            } else {
                top + collapsedH
            }
            return RecapExitAnchors(
                headerTopPx = top,
                headerBottomPx = bottom,
                headerCornerPx = cornerPx,
                headerTint = songHeaderTint,
                wordColor = hubShapeColor
            )
        }

        fun collapseHeader() {
            isPulling = false
            pullAccum[0] = 0f
            expandJob?.cancel()
            val from = expand
            expandJob = scope.launch {
                try {
                    animate(from, 0f, animationSpec = tween(380, easing = RecapExitMotion.Emphasized)) { v, _ ->
                        expand = v
                    }
                } finally {
                    expandJob = null
                }
            }
        }

        fun expandAndOpen() {
            isPulling = false
            pullAccum[0] = 0f
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            expandJob?.cancel()
            val from = expand
            val anchors = snapshotAnchors()
            expandJob = scope.launch {
                try {
                    animate(from, 1f, animationSpec = tween(420, easing = RecapExitMotion.Emphasized)) { v, _ ->
                        expand = v
                    }
                    onOpenRecapStory(anchors)
                } finally {
                    expandJob = null
                }
            }
        }

        // Reset expand silently right after the Story covers the Hub
        LaunchedEffect(storyCovering) {
            if (storyCovering) {
                expandJob?.cancel()
                expandJob = null
                expand = 0f
                isPulling = false
                pullAccum[0] = 0f
                scrollState.scrollTo(0)
            }
        }

        BackHandler(enabled = (isPulling || expand > 0.01f) && !storyCovering) {
            collapseHeader()
        }

        val pullConnection = remember(collapsedH, fallbackViewportH, nestedScrollConnection) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (!isPulling || available.y >= 0f) return Offset.Zero
                    val pullRange = (currentViewportH() - collapsedH).coerceAtLeast(1f)
                    val before = pullAccum[0]
                    pullAccum[0] = (pullAccum[0] + available.y).coerceAtLeast(0f)
                    expand = (pullAccum[0] * 0.72f / pullRange).coerceIn(0f, 0.85f)
                    if (pullAccum[0] == 0f) isPulling = false
                    return Offset(0f, pullAccum[0] - before)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput && available.y > 0f && scrollState.value == 0) {
                        isPulling = true
                        val pullRange = (currentViewportH() - collapsedH).coerceAtLeast(1f)
                        pullAccum[0] += available.y
                        expand = (pullAccum[0] * 0.72f / pullRange).coerceIn(0f, 0.85f)
                        return Offset(0f, available.y)
                    }
                    return nestedScrollConnection.onPostScroll(consumed, available, source)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!isPulling) return nestedScrollConnection.onPreFling(available)
                    if (expand > 0.12f || available.y > 900f) {
                        expandAndOpen()
                    } else {
                        collapseHeader()
                    }
                    return available
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(cs.surface)
                .onGloballyPositioned {
                    bounds.rootTopPx = it.positionInWindow().y
                    bounds.rootHeightPx = it.size.height.toFloat()
                }
                .pointerInput(storyCovering) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var prevY = down.position.y
                        var startedRawPull = false
                        var totalDownDy = 0f
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val active = event.changes.firstOrNull { it.pressed }
                            if (active == null) {
                                // Wait 1 frame so verticalScroll.onPreFling runs first for velocity flicks;
                                // if still pulling (e.g. zero-velocity release), resolve cleanly here.
                                scope.launch {
                                    withFrameNanos { }
                                    if (isPulling && expandJob == null && !storyCovering) {
                                        if (expand > 0.12f) expandAndOpen() else collapseHeader()
                                    }
                                }
                                break
                            }
                            // Fallback for tall/tablet screens where content fits without overflow (maxValue == 0)
                            if (scrollState.maxValue == 0 && scrollState.value == 0) {
                                val dy = active.position.y - prevY
                                prevY = active.position.y
                                totalDownDy += dy
                                if (!startedRawPull && totalDownDy > slop) {
                                    startedRawPull = true
                                    isPulling = true
                                }
                                if (startedRawPull) {
                                    val pullRange = (currentViewportH() - collapsedH).coerceAtLeast(1f)
                                    pullAccum[0] = (pullAccum[0] + dy).coerceAtLeast(0f)
                                    expand = (pullAccum[0] * 0.72f / pullRange).coerceIn(0f, 0.85f)
                                }
                            }
                        }
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(pullConnection)
                    // Keep verticalScroll enabled while pulling so Compose never aborts active gesture!
                    .verticalScroll(scrollState, enabled = !storyCovering)
            ) {
                // Expandable header (height grows collapsedH -> viewportH via Modifier.layout!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .layout { measurable, constraints ->
                            val targetH = currentViewportH()
                            val h = (collapsedH + (targetH - collapsedH) * expand).roundToInt()
                                .coerceAtLeast(collapsedH.roundToInt())
                            val p = measurable.measure(Constraints.fixed(constraints.maxWidth, h))
                            layout(constraints.maxWidth, h) { p.place(0, 0) }
                        }
                        .onGloballyPositioned {
                            val top = it.positionInWindow().y
                            bounds.headerTopPx = top
                            if (expand <= 0.01f) {
                                bounds.headerBottomPx = top + it.size.height
                            }
                        }
                        .graphicsLayer {
                            val rDp = HUB_CORNER_DP * (1f - expand)
                            shape = if (rDp > 0.5f) {
                                cachedHeaderBottomShape(rDp)
                            } else {
                                cachedRecapRoundedShape(0f)
                            }
                            clip = rDp > 0.5f
                        }
                        .drawBehind {
                            drawRect(lerp(songHeaderTint, expandedHeaderTint, expand))
                        }
                ) {
                    MaterialShapeBgAccent(
                        polygon = MaterialShapes.SoftBurst,
                        color = hubShapeColor,
                        cxFrac = 0.18f,
                        cyFrac = 0.42f,
                        radiusFrac = 0.50f,
                        rotationDeg = { 12f + expand * 18f }
                    )

                    // Shared RecapWordClock scrolling right-edge column matching Scene 1 & Exit 1:1 (90°, x=0.86)
                    SharedGiantWordBackdrop(
                        word = "SPATIALFLOW",
                        seconds = { RecapWordClock.secondsAt(wordNanos.longValue) },
                        color = { hubShapeColor },
                        rotationDeg = { 90f },
                        centerXFrac = { RecapExitMotion.PAGE_COLUMN_CENTER_X },
                        centerYFrac = { 0.50f },
                        rowHalfCount = 0,
                        rowFill = { 1f },
                        fontFamily = GoogleSansFlexRecapWide,
                        fontSizeDp = 154f,
                        speedDpPerSec = 26f
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(HUB_HEADER_DP.dp)
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp)
                            .graphicsLayer {
                                alpha = (1f - expand * 2.4f).coerceIn(0f, 1f)
                            },
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_applogo),
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Recap",
                                    fontFamily = GoogleSansFlexExpressive,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = cs.onSurface
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                PlayerSharedViewModel.RecapTimeRange.entries.forEach { range ->
                                    val selected = range == selectedTimeRange
                                    val label = when (range) {
                                        PlayerSharedViewModel.RecapTimeRange.WEEK -> "Week"
                                        PlayerSharedViewModel.RecapTimeRange.MONTH -> "Month"
                                        PlayerSharedViewModel.RecapTimeRange.ALL_TIME -> "All"
                                    }
                                    Surface(
                                        onClick = { onSelectTimeRange(range) },
                                        shape = if (selected) CircleShape else RoundedCornerShape(12.dp),
                                        color = if (selected) cs.primary else cs.surfaceContainerHighest,
                                        contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text(
                                            text = label,
                                            fontFamily = GoogleSansFlexLabel,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (heroSong != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable { viewModel.playSong(heroSong.toSongItem()) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(100.dp)
                                        .clip(cookieShape)
                                        .background(cs.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!heroSong.thumbnailUrl.isNullOrBlank()) {
                                        SpatialImage(
                                            model = heroSong.thumbnailUrl,
                                            contentDescription = "Top song cover",
                                            size = ImageSemanticSize.Cover,
                                            shape = cookieShape,
                                            innerBorder = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = cs.secondaryContainer,
                                        contentColor = cs.onSecondaryContainer
                                    ) {
                                        Text(
                                            text = "#1 TOP SONG • ${heroSong.count} PLAYS",
                                            fontFamily = GoogleSansFlexLabel,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            letterSpacing = 0.6.sp,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = heroSong.title,
                                        fontFamily = GoogleSansFlexRecapTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                        lineHeight = 27.sp,
                                        color = cs.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = heroSong.artist,
                                        fontFamily = GoogleSansFlexBody,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(CircleShape)
                                .clickable { expandAndOpen() },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Swipe down or tap to open Recap",
                                tint = cs.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Swipe down for recap",
                                fontFamily = GoogleSansFlexLabel,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = cs.primary,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Crisp M3 Expressive cards below (zero row blur, zero contentIn bounce!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .graphicsLayer { alpha = (1f - expand * 2.0f).coerceIn(0f, 1f) },
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Spacer(Modifier.height(4.dp))

                    val hours = recap.totalMinutes / 60L
                    val minutes = recap.totalMinutes % 60L
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = cs.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = "$hours",
                                        fontFamily = GoogleSansFlexDisplay,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 40.sp,
                                        letterSpacing = (-1.5).sp,
                                        color = cs.onSurface
                                    )
                                    Text(
                                        text = "h",
                                        fontFamily = GoogleSansFlexTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = cs.primary,
                                        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp)
                                        .width(1.dp)
                                        .height(32.dp)
                                        .background(cs.outlineVariant)
                                )
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = "$minutes",
                                        fontFamily = GoogleSansFlexDisplay,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 40.sp,
                                        letterSpacing = (-1.5).sp,
                                        color = cs.onSurface
                                    )
                                    Text(
                                        text = "m",
                                        fontFamily = GoogleSansFlexTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = cs.primary,
                                        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "${recap.uniqueSongCount} SONGS\n${recap.totalPlayCount} PLAYS",
                                    fontFamily = GoogleSansFlexLabel,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = cs.onSurfaceVariant,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { expandAndOpen() },
                                    shapes = ButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Play Recap",
                                        fontFamily = GoogleSansFlexLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        val title = "Your ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)} Recap"
                                        viewModel.createRecapPlaylist(title, recap.topSongs) { ok ->
                                            com.codetrio.spatialflow.ui.SnackbarController.showMessage(
                                                if (ok) "Saved \"$title\" playlist" else "Could not save playlist"
                                            )
                                        }
                                    },
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp)
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Create playlist from recap")
                                }
                                FilledTonalIconButton(
                                    onClick = onOpenShareSheet,
                                    shapes = IconButtonDefaults.shapes(
                                        shape = CircleShape,
                                        pressedShape = RoundedCornerShape(14.dp)
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share recap")
                                }
                            }
                        }
                    }

                    if (topFiveSongs.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = cs.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp, horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Top Songs",
                                    fontFamily = GoogleSansFlexTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = cs.onSurface,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                topFiveSongs.forEachIndexed { index, song ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { viewModel.playSong(song.toSongItem()) }
                                            .padding(horizontal = 4.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            fontFamily = GoogleSansFlexExpressive,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = if (index == 0) cs.primary else cs.onSurfaceVariant,
                                            modifier = Modifier.width(20.dp),
                                            textAlign = TextAlign.Center
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(cs.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!song.thumbnailUrl.isNullOrBlank()) {
                                                SpatialImage(
                                                    model = song.thumbnailUrl,
                                                    contentDescription = "Cover",
                                                    size = ImageSemanticSize.ThumbnailSmall,
                                                    shape = RoundedCornerShape(12.dp),
                                                    innerBorder = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = song.title,
                                                fontFamily = GoogleSansFlexTitle,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 15.sp,
                                                color = cs.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = song.artist,
                                                fontFamily = GoogleSansFlexBody,
                                                fontSize = 13.sp,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = cs.surfaceContainerHighest
                                        ) {
                                            Text(
                                                text = if (song.totalMinutes > 0L) "${song.totalMinutes}m · ${song.count}" else "${song.count}",
                                                fontFamily = GoogleSansFlexLabel,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = cs.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (recap.topArtists.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = cs.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    text = "Top Artists",
                                    fontFamily = GoogleSansFlexTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = cs.onSurface,
                                    modifier = Modifier.padding(horizontal = 20.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    itemsIndexed(
                                        items = recap.topArtists,
                                        key = { _, a -> "hub_art_${a.artist}" },
                                        contentType = { _, _ -> "hub_artist" }
                                    ) { index, item ->
                                        val imageUrl = viewModel.artistProfileMap[item.artist]
                                            ?: item.thumbnailUrl
                                            ?: recap.topSongs.firstOrNull {
                                                it.artist.equals(item.artist, ignoreCase = true) ||
                                                    it.artist.contains(item.artist, ignoreCase = true)
                                            }?.thumbnailUrl
                                        Column(
                                            modifier = Modifier
                                                .width(82.dp)
                                                .clickable { onNavigateToExplore() },
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            val avatarShape = if (index == 0) artistAvatarShape else CircleShape
                                            Box(
                                                modifier = Modifier
                                                    .size(70.dp)
                                                    .clip(avatarShape)
                                                    .background(cs.surfaceContainerHighest),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!imageUrl.isNullOrBlank()) {
                                                    SpatialImage(
                                                        model = imageUrl,
                                                        contentDescription = "Artist picture",
                                                        size = ImageSemanticSize.ThumbnailSmall,
                                                        shape = avatarShape,
                                                        innerBorder = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.Person, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(28.dp))
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = item.artist,
                                                fontFamily = GoogleSansFlexLabel,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = cs.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                            Text(
                                                text = if (item.totalMinutes > 0L) "${item.totalMinutes}m · ${item.count}" else "${item.count} plays",
                                                fontFamily = GoogleSansFlexBody,
                                                fontSize = 11.sp,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(140.dp))
                }
            }
        }
    }
}

private val HeaderBottomShapeCache = android.util.SparseArray<androidx.compose.ui.graphics.Shape>()

private fun cachedHeaderBottomShape(radiusDp: Float): androidx.compose.ui.graphics.Shape {
    val key = radiusDp.roundToInt().coerceAtLeast(1)
    synchronized(HeaderBottomShapeCache) {
        HeaderBottomShapeCache.get(key)?.let { return it }
        val r = key.dp
        return RoundedCornerShape(bottomStart = r, bottomEnd = r)
            .also { HeaderBottomShapeCache.put(key, it) }
    }
}

private fun PlayerSharedViewModel.TopSongStat.toSongItem(): SongItem {
    val localId = songId.toLongOrNull()
    return if (localId != null && (thumbnailUrl == null || !thumbnailUrl.startsWith("http"))) {
        SongItem(
            id = localId,
            title = title,
            artist = artist,
            albumId = -1L,
            path = thumbnailUrl,
            duration = 0L,
            dateAdded = System.currentTimeMillis(),
            data = thumbnailUrl
        )
    } else {
        SongItem.createOnlineSong(
            videoId = songId,
            title = title,
            artist = artist,
            streamUrl = null,
            durationMs = 0L,
            thumbnailUrl = thumbnailUrl
        )
    }
}
