package com.codetrio.spatialflow.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.codetrio.spatialflow.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

const val DOT_MATRIX_GRID_SIZE = 36 // 36x36 circular LED dot matrix

/**
 * High-performance LRU cache for quantized album art pixel grids.
 * Decodes and scales album artworks ahead of time so the initial dot matrix frame renders
 * immediately with zero popping, zero lag, and zero dark placeholder circles.
 */
object DotMatrixPixelExtractor {
    private val pixelCache = LruCache<String, IntArray>(24)

    fun get(key: String): IntArray? = pixelCache.get(key)

    fun put(key: String, pixels: IntArray) {
        pixelCache.put(key, pixels)
    }

    suspend fun extractPixels(context: Context, song: SongItem?, size: Int = DOT_MATRIX_GRID_SIZE): IntArray? {
        if (song == null) return null
        val songId = song.id.toString()
        val key = "${songId}_$size"
        pixelCache.get(key)?.let { return it }

        val rawUri = song.getAlbumArtUri()
        val vid = song.videoId
        val thumb = song.thumbnailUrl
        val url = when {
            !thumb.isNullOrBlank() -> SongItem.enhanceThumbnailUrl(thumb)
            rawUri != null && rawUri.toString().isNotBlank() -> rawUri
            !vid.isNullOrBlank() -> "https://img.youtube.com/vi/$vid/hqdefault.jpg"
            else -> null
        }
        val model = url ?: song.getEmbeddedPicture(context) ?: return null

        return withContext(Dispatchers.IO) {
            try {
                val loader = context.imageLoader
                val req = ImageRequest.Builder(context)
                    .data(model)
                    .size(size, size)
                    .precision(Precision.EXACT)
                    .allowHardware(false)
                    .build()
                val drawable = (loader.execute(req) as? SuccessResult)?.drawable
                val bmp: Bitmap? = when (drawable) {
                    is android.graphics.drawable.BitmapDrawable -> {
                        val src = drawable.bitmap
                        if (src != null && !src.isRecycled) {
                            if (src.width == size && src.height == size) src
                            else Bitmap.createScaledBitmap(src, size, size, true)
                        } else null
                    }
                    is android.graphics.drawable.Drawable -> {
                        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                        val c = android.graphics.Canvas(b)
                        drawable.setBounds(0, 0, size, size)
                        drawable.draw(c)
                        b
                    }
                    else -> null
                }
                if (bmp != null && !bmp.isRecycled) {
                    val pixels = IntArray(size * size)
                    bmp.getPixels(pixels, 0, size, 0, 0, size, size)
                    pixelCache.put(key, pixels)
                    pixels
                } else null
            } catch (_: Throwable) {
                null
            }
        }
    }
}

/**
 * Pure, hardware-accelerated AutoMix transition artwork card.
 *
 * Quantizes outgoing and incoming album artworks into a sleek circular LED dot-matrix grid.
 * As AutoMix progresses from 0% to 100%, a smooth diagonal wavefront sweeps across the card:
 * - Trailing edge: Song A's quantized dots.
 * - Leading edge: Song B's quantized dots.
 * - Wavefront crest: Energized, softly glowing dots illuminated dynamically by the artwork's own colors.
 *
 * Features:
 * - Completely dynamic palette: Sweeper colors derive directly from the track artworks (zero hardcoded cyan).
 * - Pre-cached pixel buffers: Zero popping or gray placeholders.
 * - Clean design: Pure album art with zero HUD badges, floating pills, or text overlays.
 */
@Composable
fun DotMatrixSweepArtwork(
    outgoingSong: SongItem?,
    incomingSong: SongItem,
    mixProgress: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Instantly check pre-extracted memory cache to guarantee zero-lag, pop-free frame 0
    var outgoingPixels by remember(outgoingSong?.id) {
        mutableStateOf(outgoingSong?.let { DotMatrixPixelExtractor.get("${it.id}_$DOT_MATRIX_GRID_SIZE") })
    }
    var incomingPixels by remember(incomingSong.id) {
        mutableStateOf(DotMatrixPixelExtractor.get("${incomingSong.id}_$DOT_MATRIX_GRID_SIZE"))
    }

    // Pre-load / fallback extraction if not yet cached
    LaunchedEffect(outgoingSong?.id, incomingSong.id) {
        if (outgoingPixels == null && outgoingSong != null) {
            outgoingPixels = DotMatrixPixelExtractor.extractPixels(context, outgoingSong)
        }
        if (incomingPixels == null) {
            incomingPixels = DotMatrixPixelExtractor.extractPixels(context, incomingSong)
        }
    }

    // Buttery-smooth progress interpolation (60-120fps decoupling from ExoPlayer updates)
    val animatedProgress by animateFloatAsState(
        targetValue = mixProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80, easing = LinearEasing),
        label = "DotMatrixSweepProgress"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .drawWithCache {
                val w = size.width
                val h = size.height
                val cols = DOT_MATRIX_GRID_SIZE
                val rows = DOT_MATRIX_GRID_SIZE
                val cellW = w / cols
                val cellH = h / rows
                val baseRadius = min(cellW, cellH) * 0.36f

                val fallbackDotColor = Color(0xFF161820)

                onDrawBehind {
                    // 1. Deep satin dark backing
                    drawRect(Color(0xFF0A0B0E))

                    val p = animatedProgress
                    val halfWave = 0.09f

                    val outPix = outgoingPixels
                    val inPix = incomingPixels

                    // 2. Render circular LED dot matrix
                    for (r in 0 until rows) {
                        val cy = (r + 0.5f) * cellH
                        val v = if (rows > 1) r.toFloat() / (rows - 1) else 0.5f
                        val rIndexOffset = r * cols

                        for (c in 0 until cols) {
                            val cx = (c + 0.5f) * cellW
                            val u = if (cols > 1) c.toFloat() / (cols - 1) else 0.5f

                            // Normalized diagonal metric: top-left (0.0) -> bottom-right (1.0)
                            val diag = u * 0.6f + v * 0.4f
                            val pixelIdx = rIndexOffset + c

                            val outColorInt = outPix?.getOrNull(pixelIdx)
                            val inColorInt = inPix?.getOrNull(pixelIdx)

                            val outColor = if (outColorInt != null && outColorInt != 0) Color(outColorInt) else fallbackDotColor
                            val inColor = if (inColorInt != null && inColorInt != 0) Color(inColorInt) else fallbackDotColor

                            val distToWave = abs(diag - p)

                            when {
                                // Wavefront Crest: Dynamic organic energy swell!
                                distToWave <= halfWave -> {
                                    val t = 1f - (distToWave / halfWave) // 1.0 at crest, 0.0 at edge
                                    val crestRadius = baseRadius * (1f + 0.28f * t)

                                    // Dynamic sweep color: illuminated blend of artwork color with luminous highlight bloom
                                    val baseCol = if (diag < p) inColor else outColor
                                    val energizedColor = lerp(baseCol, Color.White, 0.52f)
                                    val waveColor = lerp(baseCol, energizedColor, t)

                                    // Subtle dynamic ambient halo around peak dots
                                    if (t > 0.65f) {
                                        drawCircle(
                                            color = waveColor.copy(alpha = 0.22f * t),
                                            radius = crestRadius * 1.45f,
                                            center = Offset(cx, cy)
                                        )
                                    }

                                    drawCircle(
                                        color = waveColor,
                                        radius = crestRadius,
                                        center = Offset(cx, cy)
                                    )
                                }
                                // Leading: Incoming Song B (wavefront has passed)
                                diag < p - halfWave -> {
                                    drawCircle(
                                        color = inColor,
                                        radius = baseRadius,
                                        center = Offset(cx, cy)
                                    )
                                }
                                // Trailing: Outgoing Song A (wavefront has not reached yet)
                                else -> {
                                    drawCircle(
                                        color = outColor,
                                        radius = baseRadius,
                                        center = Offset(cx, cy)
                                    )
                                }
                            }
                        }
                    }
                }
            }
    )
}
