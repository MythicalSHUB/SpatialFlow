package com.codetrio.spatialflow.ui.library.recap.story.components

import android.util.SparseArray
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.library.recap.story.data.RecapArtwork
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapDisplayWideFont
import kotlin.math.abs
import kotlin.math.roundToInt

/** Synchronous bitmap cache provided during offscreen PNG & 1080p60 MP4 export. */
val LocalRecapPreloadedArt = compositionLocalOf<Map<String, ImageBitmap>> { emptyMap() }

/** Verified first-working candidate URL map populated by bounded background probing. */
val LocalRecapWorkingUrls = compositionLocalOf<Map<String, String>> { emptyMap() }

/** Default Coil decode size for regular hero cards; dense tiles pass [RECAP_TILE_ART_PX], Slide 8 passes up to [RECAP_MAX_ART_PX]. */
const val RECAP_UNIFIED_ART_PX = 720
const val RECAP_TILE_ART_PX = 480
const val RECAP_MAX_ART_PX = 1440

/** Cached rounded-corner shapes quantized to integer dp so animations never allocate shapes per frame. */
private val CachedCardShapes = SparseArray<Shape>()

fun cachedRecapRoundedShape(cornerRadiusDp: Float): Shape {
    val key = cornerRadiusDp.roundToInt().coerceAtLeast(0)
    if (key == 0) return RectangleShape
    synchronized(CachedCardShapes) {
        CachedCardShapes.get(key)?.let { return it }
        return RoundedCornerShape(key.dp).also { CachedCardShapes.put(key, it) }
    }
}

/**
 * Builds deduplicated candidate URLs for [artwork] appending YouTube `sddefault` / `hqdefault` / `mqdefault` fallbacks.
 */
fun buildRecapArtworkCandidates(artwork: RecapArtwork): List<String> = buildList {
    fun addClean(raw: String?) {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        if (trimmed != null && !contains(trimmed)) add(trimmed)
    }
    addClean(artwork.url)
    addClean(artwork.fallbackUrl)
    val existing = toList()
    for (u in existing) {
        if (u.contains("ytimg.com", ignoreCase = true)) {
            if (u.contains("maxresdefault.jpg")) {
                addClean(u.replace("maxresdefault.jpg", "sddefault.jpg"))
                addClean(u.replace("maxresdefault.jpg", "hqdefault.jpg"))
            } else if (u.contains("sddefault.jpg")) {
                addClean(u.replace("sddefault.jpg", "hqdefault.jpg"))
            }
            if (u.contains("hqdefault.jpg")) {
                addClean(u.replace("hqdefault.jpg", "mqdefault.jpg"))
            }
        }
    }
}

/**
 * High-performance artwork renderer:
 * - During export: synchronous [ImageBitmap] from [LocalRecapPreloadedArt].
 * - Live playback: decodes at [decodeSizePx] (`480` for dense tiles = −55% VRAM, `720` for hero/full-bleed),
 *   stops composing/drawing [ProceduralAlbumCover] once Coil finishes loading (zero hidden overdraw!),
 *   caches gradient [Brush]es via `drawWithCache`, and reuses quantized `RoundedCornerShape`s.
 */
@Composable
fun RecapArtworkCard(
    artwork: RecapArtwork,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    showProceduralLabel: Boolean = true,
    highResSizePx: Int = RECAP_UNIFIED_ART_PX,
    decodeSizePx: Int = highResSizePx.coerceIn(240, RECAP_MAX_ART_PX),
    contentDescription: String? = null
) {
    val shape: Shape = cachedRecapRoundedShape(cornerRadius.value)
    val filterQuality = if (decodeSizePx >= 1080) FilterQuality.High else FilterQuality.Medium

    // 1. Synchronous export bitmap lookup
    val preloadedMap = LocalRecapPreloadedArt.current
    val preloadedBitmap = remember(preloadedMap, artwork.id, artwork.url, artwork.fallbackUrl) {
        if (preloadedMap.isEmpty()) null
        else preloadedMap[artwork.url] ?: preloadedMap[artwork.fallbackUrl] ?: preloadedMap[artwork.id]
    }
    if (preloadedBitmap != null) {
        Image(
            bitmap = preloadedBitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            filterQuality = filterQuality,
            modifier = modifier.clip(shape)
        )
        return
    }

    // 2. Live Coil load with cache-key parity and automatic fallback
    val context = LocalContext.current.applicationContext
    val workingUrls = LocalRecapWorkingUrls.current
    val candidates = remember(artwork.id, artwork.url, artwork.fallbackUrl, workingUrls) {
        val base = buildRecapArtworkCandidates(artwork)
        val verified = workingUrls[artwork.id]
            ?: artwork.url?.let { workingUrls[it] }
            ?: artwork.fallbackUrl?.let { workingUrls[it] }
        if (verified != null && verified.isNotBlank()) {
            listOf(verified) + base.filterNot { it == verified }
        } else {
            base
        }
    }
    var candidateIdx by remember(artwork.id, artwork.url, artwork.fallbackUrl, candidates) {
        mutableIntStateOf(0)
    }
    val activeUrl = candidates.getOrNull(candidateIdx)
    val exactRequest = remember(activeUrl, decodeSizePx, context) {
        activeUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey("recap_art_${decodeSizePx}_$url")
                .diskCacheKey("recap_art_$url")
                .size(decodeSizePx, decodeSizePx)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(0)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }
    var isLoaded by remember(exactRequest) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(artwork.secondaryColorArgb))
    ) {
        // Stop drawing hidden procedural gradients once the real image is loaded!
        if (!isLoaded) {
            ProceduralAlbumCover(
                artwork = artwork,
                showLabel = showProceduralLabel && activeUrl == null,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (exactRequest != null) {
            SpatialImage(
                model = exactRequest,
                contentDescription = contentDescription,
                size = if (decodeSizePx >= 640) ImageSemanticSize.Cover else ImageSemanticSize.ThumbnailLarge,
                shape = shape,
                innerBorder = null,
                crossfade = false,
                showShimmer = false,
                showBackground = false,
                contentScale = ContentScale.Crop,
                filterQuality = filterQuality,
                onSuccess = { isLoaded = true },
                onError = {
                    isLoaded = false
                    if (candidateIdx < candidates.size) {
                        candidateIdx += 1
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun ProceduralAlbumCover(
    artwork: RecapArtwork,
    showLabel: Boolean,
    modifier: Modifier = Modifier
) {
    val seed = remember(artwork.id) { abs(artwork.id.hashCode()) }
    val primary = Color(artwork.primaryColorArgb)
    val secondary = Color(artwork.secondaryColorArgb)
    val accent = Color(artwork.accentColorArgb)

    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val cx = w * (0.28f + ((seed % 44) / 100f))
            val cy = h * (0.24f + (((seed / 7) % 52) / 100f))
            val bgBrush = Brush.linearGradient(
                colors = listOf(secondary, primary.copy(alpha = 0.85f), accent),
                start = Offset.Zero,
                end = Offset(w, h)
            )
            val glowBrush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.72f), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.85f
            )
            val circleCenter = Offset(w * 0.5f, h * 0.48f)
            val minDim = minOf(w, h)
            onDrawBehind {
                drawRect(brush = bgBrush)
                drawCircle(brush = glowBrush, radius = w * 0.85f, center = Offset(cx, cy))
                drawCircle(color = primary.copy(alpha = 0.35f), radius = minDim * 0.36f, center = circleCenter)
                drawCircle(color = secondary.copy(alpha = 0.65f), radius = minDim * 0.14f, center = circleCenter)
            }
        }
    ) {
        if (showLabel && artwork.label.isNotBlank()) {
            SingleLineFitText(
                text = artwork.label,
                maxFontSize = 12.sp,
                minFontSize = 8.sp,
                stripTitleTags = true,
                style = androidx.compose.ui.text.TextStyle(
                    fontFamily = RecapDisplayWideFont,
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.78f)
                ),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            )
        }
    }
}
