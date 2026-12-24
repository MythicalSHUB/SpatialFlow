@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.explore

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.ui.library.recap.RecapStoryDialog
import com.codetrio.spatialflow.ui.library.recap.story.components.SingleLineFitText
import com.codetrio.spatialflow.ui.library.recap.story.components.buildMaterialEmblemPath
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapDisplayWideFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapHeadlineFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexBody
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLabel
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Single feature flag controlling the temporary 2026 Year-End Recap banner on Explore.
 * Set to `false` (or delete this file + its 1-line ExploreHome slot) to remove cleanly.
 */
const val ENABLE_RECAP_2026_BANNER = true

private const val BANNER_YEAR = 2026

/**
 * Self-contained temporary Spotify Wrapped–style 2026 Recap banner pinned directly
 * below the Explore search bar. Uses real listening history only (hidden if empty)
 * and launches [RecapStoryDialog] directly on tap.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun RecapExploreBanner2026Slot(
    playerSharedViewModel: PlayerSharedViewModel?,
    modifier: Modifier = Modifier
) {
    if (!ENABLE_RECAP_2026_BANNER || playerSharedViewModel == null) return

    val recap by playerSharedViewModel.listeningRecapFlow.collectAsStateWithLifecycle()
    val currentRecap = recap ?: return
    val topSong = currentRecap.topSongs.firstOrNull() ?: return

    val context = LocalContext.current
    var showStoryDialog by remember { mutableStateOf(false) }

    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val fallbackSecondary = MaterialTheme.colorScheme.tertiary
    val topThumbUrl = topSong.thumbnailUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

    // Key strictly on topThumbUrl so app theme changes never wipe or re-extract banner art colors.
    var extractedPair by remember(topThumbUrl) {
        mutableStateOf<Pair<Color, Color>?>(null)
    }

    LaunchedEffect(topThumbUrl) {
        val raw = topThumbUrl ?: return@LaunchedEffect
        val pair = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(raw.resizeCDN(240))
                    .size(96, 96)
                    .allowHardware(false)
                    .build()
                val bmp = (context.imageLoader.execute(req).drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching null
                RecapPalette.extractSwatchPair(bmp, Color(0xFF8A8A94), Color(0xFF3E3E46))
            }.getOrNull()
        }
        if (pair != null) {
            extractedPair = pair
        }
    }

    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val startBg by animateColorAsState(
        targetValue = extractedPair?.first ?: fallbackPrimary,
        animationSpec = effectsSpec,
        label = "RecapBannerStartBg"
    )
    val endBg by animateColorAsState(
        targetValue = extractedPair?.second ?: fallbackSecondary,
        animationSpec = effectsSpec,
        label = "RecapBannerEndBg"
    )
    val darkInk = Color(0xFF0E0E10)
    val darkMinContrast = minOf(
        RecapPalette.contrastRatio(darkInk, startBg),
        RecapPalette.contrastRatio(darkInk, endBg)
    )
    val lightMinContrast = minOf(
        RecapPalette.contrastRatio(Color.White, startBg),
        RecapPalette.contrastRatio(Color.White, endBg)
    )
    val inkColor by animateColorAsState(
        targetValue = if (darkMinContrast >= lightMinContrast) darkInk else Color.White,
        animationSpec = effectsSpec,
        label = "RecapBannerInk"
    )
    val accentPillBg = inkColor
    val accentPillInk by animateColorAsState(
        targetValue = RecapPalette.ensureContrast(startBg, inkColor, 4.5),
        animationSpec = effectsSpec,
        label = "RecapBannerPillInk"
    )
    val formattedMinutes = remember(currentRecap.totalMinutes) {
        String.format(Locale.getDefault(), "%,d", currentRecap.totalMinutes)
    }
    val topArtistName = currentRecap.topArtists.firstOrNull()?.artist ?: topSong.artist
    val openRecap = remember { { showStoryDialog = true } }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClickLabel = "Open $BANNER_YEAR Recap", onClick = openRecap)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "$BANNER_YEAR Music Recap. $formattedMinutes minutes, top artist $topArtistName."
                onClick(label = "Open $BANNER_YEAR Recap") {
                    openRecap()
                    true
                }
            },
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, inkColor.copy(alpha = 0.14f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val bgBrush = Brush.linearGradient(
                        colors = listOf(startBg, endBg),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                    val burstPath = buildMaterialEmblemPath(
                        radius = minOf(w, h) * 0.92f,
                        polygon = MaterialShapes.SoftBurst
                    )
                    val ribbonPath = Path().apply {
                        moveTo(w * 0.54f, 0f)
                        lineTo(w * 0.72f, 0f)
                        lineTo(w * 0.44f, h)
                        lineTo(w * 0.26f, h)
                        close()
                    }
                    onDrawBehind {
                        drawRect(brush = bgBrush)
                        drawPath(ribbonPath, color = Color.White.copy(alpha = 0.10f))
                        withTransform({
                            translate(w * 0.90f, h * 0.50f)
                            rotate(18f)
                        }) {
                            drawPath(burstPath, color = inkColor.copy(alpha = 0.10f))
                        }
                    }
                }
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SingleLineFitText(
                        text = "$BANNER_YEAR RECAP",
                        maxFontSize = 12.sp,
                        minFontSize = 9.sp,
                        style = TextStyle(
                            fontFamily = RecapDisplayWideFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp,
                            letterSpacing = 1.4.sp,
                            color = inkColor.copy(alpha = 0.80f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleLineFitText(
                        text = "Your year in music",
                        maxFontSize = 26.sp,
                        minFontSize = 16.sp,
                        style = TextStyle(
                            fontFamily = RecapHeadlineFont,
                            fontWeight = FontWeight.Black,
                            fontSize = 26.sp,
                            letterSpacing = (-0.6).sp,
                            color = inkColor
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleLineFitText(
                        text = "$formattedMinutes min · $topArtistName",
                        maxFontSize = 14.sp,
                        minFontSize = 10.sp,
                        style = TextStyle(
                            fontFamily = GoogleSansFlexBody,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = inkColor.copy(alpha = 0.86f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = openRecap,
                        shapes = ButtonDefaults.shapes(
                            shape = CircleShape,
                            pressedShape = RoundedCornerShape(10.dp)
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentPillBg,
                            contentColor = accentPillInk
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        SingleLineFitText(
                            text = "Play",
                            maxFontSize = 14.sp,
                            minFontSize = 11.sp,
                            style = TextStyle(
                                fontFamily = GoogleSansFlexLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = accentPillInk
                            )
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = inkColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(88.dp)
                ) {
                    if (!topSong.thumbnailUrl.isNullOrBlank()) {
                        SpatialImage(
                            model = topSong.thumbnailUrl,
                            contentDescription = null,
                            size = ImageSemanticSize.ThumbnailLarge,
                            shape = RoundedCornerShape(18.dp),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SingleLineFitText(
                                text = "26",
                                maxFontSize = 36.sp,
                                minFontSize = 20.sp,
                                style = TextStyle(
                                    fontFamily = RecapDisplayWideFont,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 36.sp,
                                    color = inkColor
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStoryDialog) {
        LaunchedEffect(currentRecap.topArtists) {
            currentRecap.topArtists.forEach { item ->
                if (!item.thumbnailUrl.isNullOrEmpty() && playerSharedViewModel.artistProfileMap[item.artist] == null) {
                    playerSharedViewModel.artistProfileMap[item.artist] = item.thumbnailUrl
                }
                playerSharedViewModel.resolveArtistProfileImage(item.artist)
            }
        }
        RecapStoryDialog(
            recap = currentRecap,
            timeRangeLabel = "$BANNER_YEAR Recap",
            viewModel = playerSharedViewModel,
            onDismissRequest = { showStoryDialog = false }
        )
    }
}
