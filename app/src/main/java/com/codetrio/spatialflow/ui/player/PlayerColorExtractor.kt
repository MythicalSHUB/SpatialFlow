package com.codetrio.spatialflow.ui.player

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette

data class ExtractedPaletteColors(
    val dominant: Color,
    val vibrant: Color,
    val darkMuted: Color,
    val lightVibrant: Color,
    val accent: Color,
    val darkVibrant: Color = dominant,
    val topRegionLuminance: Float = 0.15f,
    val topLeftLuminance: Float = topRegionLuminance,
    val lowerRegionLuminance: Float = 0.15f,
    val lowerRegionColor: Color = darkMuted
) {
    companion object {
        val Default = ExtractedPaletteColors(
            dominant = Color(0xFF1A1A1A),
            vibrant = Color(0xFF333333),
            darkMuted = Color(0xFF121212),
            lightVibrant = Color(0xFFEEEEEE),
            accent = Color(0xFFFFFFFF),
            darkVibrant = Color(0xFF1A1A1A),
            topRegionLuminance = 0.15f,
            topLeftLuminance = 0.15f,
            lowerRegionLuminance = 0.15f,
            lowerRegionColor = Color(0xFF121212)
        )
    }
}

data class RegionVisualStats(
    val luminance: Float,
    val averageColor: Color
)

/**
 * Extracts and caches rich ambient palette colors from album art bitmaps using AndroidX Palette.
 */
object PlayerColorExtractor {

    private val cache = LruCache<String, ExtractedPaletteColors>(50)

    fun getCached(key: String?): ExtractedPaletteColors? {
        if (key == null) return null
        return cache.get(key)
    }

    fun putInCache(key: String?, colors: ExtractedPaletteColors) {
        if (key != null) {
            cache.put(key, colors)
        }
    }

    fun extractFromBitmap(key: String?, bitmap: Bitmap?): ExtractedPaletteColors {
        if (key != null) {
            cache.get(key)?.let { return it }
        }
        if (bitmap == null) return ExtractedPaletteColors.Default

        // Downscale bitmap to max area 6400 (80x80) for <3ms extraction latency
        val palette = Palette.from(bitmap)
            .resizeBitmapArea(6400)
            .maximumColorCount(16)
            .generate()

        val dominantInt = palette.getDominantColor(0xFF1A1A1A.toInt())
        val darkVibrantInt = palette.getDarkVibrantColor(dominantInt)
        val darkMutedInt = palette.getDarkMutedColor(darkVibrantInt)
        val vibrantInt = palette.getVibrantColor(palette.getLightVibrantColor(dominantInt))
        val lightVibrantInt = palette.getLightVibrantColor(palette.getVibrantColor(0xFFFFFFFF.toInt()))
        val accentInt = palette.getVibrantColor(dominantInt)

        val lowerStats = sampleRegionStats(bitmap, 0f, 0.58f, 1f, 1f)
        val colors = ExtractedPaletteColors(
            dominant = Color(dominantInt),
            vibrant = Color(vibrantInt),
            darkMuted = Color(darkMutedInt),
            lightVibrant = Color(lightVibrantInt),
            accent = Color(accentInt),
            darkVibrant = Color(darkVibrantInt),
            topRegionLuminance = sampleRegionLuminance(bitmap, 0f, 0f, 1f, 0.18f),
            topLeftLuminance = sampleRegionLuminance(bitmap, 0f, 0f, 0.35f, 0.18f),
            lowerRegionLuminance = lowerStats.luminance,
            lowerRegionColor = lowerStats.averageColor
        )

        if (key != null) {
            cache.put(key, colors)
        }

        return colors
    }

    /**
     * Samples average relative luminance (0f..1f) and average RGB color of a normalized rectangle
     * using a single strided IntArray pass.
     */
    fun sampleRegionStats(
        bitmap: Bitmap?,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): RegionVisualStats {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return RegionVisualStats(0.15f, Color(0xFF1A1A1A))
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            bitmap.config == Bitmap.Config.HARDWARE
        ) {
            return RegionVisualStats(0.15f, Color(0xFF1A1A1A))
        }

        val w = bitmap.width
        val h = bitmap.height
        val x0 = (w * leftFrac).toInt().coerceIn(0, w - 1)
        val y0 = (h * topFrac).toInt().coerceIn(0, h - 1)
        val x1 = (w * rightFrac).toInt().coerceIn(x0 + 1, w)
        val y1 = (h * bottomFrac).toInt().coerceIn(y0 + 1, h)
        val regionW = x1 - x0
        val regionH = y1 - y0
        if (regionW <= 0 || regionH <= 0) return RegionVisualStats(0.15f, Color(0xFF1A1A1A))

        val stepX = (regionW / 20).coerceAtLeast(1)
        val stepY = (regionH / 16).coerceAtLeast(1)
        val pixels = IntArray(regionW * regionH)
        return try {
            bitmap.getPixels(pixels, 0, regionW, x0, y0, regionW, regionH)
            var sumLum = 0.0
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0
            var y = 0
            while (y < regionH) {
                val rowOffset = y * regionW
                var x = 0
                while (x < regionW) {
                    val c = pixels[rowOffset + x]
                    sumLum += androidx.core.graphics.ColorUtils.calculateLuminance(c)
                    sumR += (c shr 16) and 0xFF
                    sumG += (c shr 8) and 0xFF
                    sumB += c and 0xFF
                    count++
                    x += stepX
                }
                y += stepY
            }
            if (count > 0) {
                val avgR = (sumR / count).toInt().coerceIn(0, 255)
                val avgG = (sumG / count).toInt().coerceIn(0, 255)
                val avgB = (sumB / count).toInt().coerceIn(0, 255)
                RegionVisualStats(
                    luminance = (sumLum / count).toFloat().coerceIn(0f, 1f),
                    averageColor = Color(android.graphics.Color.rgb(avgR, avgG, avgB))
                )
            } else {
                RegionVisualStats(0.15f, Color(0xFF1A1A1A))
            }
        } catch (_: Exception) {
            RegionVisualStats(0.15f, Color(0xFF1A1A1A))
        }
    }

    /**
     * Samples average relative luminance (0f..1f) of a normalized rectangle using a strided IntArray pass.
     */
    fun sampleRegionLuminance(
        bitmap: Bitmap?,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Float = sampleRegionStats(bitmap, leftFrac, topFrac, rightFrac, bottomFrac).luminance

    fun extractFrameFromVideo(
        videoUrl: String,
        context: android.content.Context,
        mediaId: String? = null
    ): Bitmap? {
        val retriever = android.media.MediaMetadataRetriever()
        val providerName = when {
            videoUrl.contains("scdn.co") || videoUrl.contains("spotify") -> "Spotify"
            videoUrl.contains("apple") || videoUrl.contains("mzstatic") -> "Apple Music"
            else -> "Canvas"
        }
        android.util.Log.d("CanvasColorExtraction", "Capturing frame from [$providerName] URL: $videoUrl")

        var tempFile: java.io.File? = null
        return try {
            if (videoUrl.startsWith("http://") || videoUrl.startsWith("https://")) {
                val cacheDir = java.io.File(context.cacheDir, "canvas_cache")
                val urlHash = (videoUrl.hashCode().toLong() and 0xFFFFFFFFL).toString(16)
                val cachedFile = cacheDir.listFiles()?.firstOrNull { f ->
                    f.isFile && f.length() > 0 && (f.name.contains(urlHash) || (!mediaId.isNullOrBlank() && f.name.startsWith(mediaId)))
                }

                val videoPath = if (cachedFile != null && cachedFile.exists()) {
                    android.util.Log.d("CanvasColorExtraction", "Using cached canvas video: ${cachedFile.absolutePath}")
                    cachedFile.absolutePath
                } else {
                    tempFile = java.io.File.createTempFile("canvas_probe_", ".mp4", context.cacheDir)
                    val conn = java.net.URL(videoUrl).openConnection() as java.net.HttpURLConnection
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    com.codetrio.spatialflow.data.muzo.MuzoAccountManager
                        .resolveMediaRequestHeaders(videoUrl)
                        .forEach { (k, v) -> conn.setRequestProperty(k, v) }
                    conn.connectTimeout = 8_000
                    conn.readTimeout = 8_000
                    if (conn.responseCode !in 200..299) {
                        conn.disconnect()
                        return null
                    }
                    conn.inputStream.use { input ->
                        tempFile.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            var totalRead = 0
                            var bytesRead: Int
                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                                totalRead += bytesRead
                                if (totalRead > 4 * 1024 * 1024) break // 4MB safety limit
                            }
                        }
                    }
                    android.util.Log.d("CanvasColorExtraction", "Downloaded probe video (${tempFile.length()} bytes)")
                    tempFile.absolutePath
                }

                retriever.setDataSource(videoPath)
            } else {
                retriever.setDataSource(videoUrl)
            }

            val bitmap = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(1_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                    ?: retriever.frameAtTime
            } else {
                retriever.getFrameAtTime(1_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            }

            if (bitmap != null) {
                android.util.Log.d("CanvasColorExtraction", "SUCCESS: Captured frame (${bitmap.width}x${bitmap.height}) from [$providerName]!")
            } else {
                android.util.Log.w("CanvasColorExtraction", "WARNING: Frame decode returned null from [$providerName]!")
            }
            bitmap
        } catch (e: Exception) {
            android.util.Log.e("CanvasColorExtraction", "FAILED to extract frame from [$providerName]: ${e.message}", e)
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
            try { tempFile?.delete() } catch (_: Exception) {}
        }
    }
}
