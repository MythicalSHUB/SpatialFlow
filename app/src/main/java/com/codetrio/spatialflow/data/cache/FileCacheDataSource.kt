@file:OptIn(coil.annotation.ExperimentalCoilApi::class)

package com.codetrio.spatialflow.data.cache

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.StatFs
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import coil.imageLoader
import com.codetrio.spatialflow.data.lyrics.engine.LyricsCacheManager
import com.codetrio.spatialflow.data.network.NetworkHub
import com.codetrio.spatialflow.domain.error.DataError
import com.codetrio.spatialflow.domain.error.EmptyResult
import com.codetrio.spatialflow.domain.error.Result
import com.codetrio.spatialflow.domain.model.CacheBreakdown
import com.codetrio.spatialflow.domain.model.CacheCategory
import com.codetrio.spatialflow.domain.model.CategoryCacheInfo
import com.codetrio.spatialflow.domain.repository.LocalCacheDataSource
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtworkPlaybackCache
import com.codetrio.spatialflow.ui.player.canvas.CanvasPlayerResources
import com.codetrio.spatialflow.ui.player.canvas.SongCanvasProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

@Singleton
@OptIn(UnstableApi::class)
class FileCacheDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val simpleCacheProvider: Provider<SimpleCache>
) : LocalCacheDataSource {

    companion object {
        private const val TAG = "FileCacheDataSource"
        private const val LOW_STORAGE_THRESHOLD_BYTES = 500L * 1024L * 1024L // 500 MB
        private const val CANVAS_TOTAL_QUOTA_MB = 178 // 128 MB playback cache + 50 MB stream cache
        private val TEMP_FILE_PREFIXES = arrayOf("temp_", "8d_audio_", "8d", "canvas_probe_")
        private val CACHE_SUBDIRS = arrayOf("SpatialFlow_output", "images", "shared_recaps", "8d")
    }

    private val prefs by lazy {
        context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
    }

    private val _cacheBreakdown = MutableStateFlow(CacheBreakdown.Initial)
    override val cacheBreakdown: StateFlow<CacheBreakdown> = _cacheBreakdown.asStateFlow()

    override suspend fun refreshCacheSizes() = withContext(Dispatchers.IO) {
        try {
            _cacheBreakdown.value = _cacheBreakdown.value.copy(isCalculating = true)

            // 1. Song audio cache
            val songMaxMb = prefs.getInt("song_cache_max_size", 256)
            val songQuotaBytes = if (songMaxMb <= 0) 0L else songMaxMb.toLong() * 1024L * 1024L
            val songBytes = getSongCacheBytes()

            // 2. Image cache
            val imageMaxMb = prefs.getInt("image_cache_max_size", 128)
            val imageQuotaBytes = if (imageMaxMb <= 0) 0L else imageMaxMb.toLong() * 1024L * 1024L
            val imageBytes = getImageCacheBytes()

            // 3. Canvas video loops
            val canvasQuotaBytes = CANVAS_TOTAL_QUOTA_MB.toLong() * 1024L * 1024L
            val canvasBytes = getCanvasCacheBytes()

            // 4. Network and temp files (InnerTube HTTP + NetworkHub HTTP + Lyrics + temp)
            val networkTempQuotaBytes = 148L * 1024L * 1024L // 100 MB InnerTube + 32 MB API + 16 MB Lyrics
            val networkTempBytes = getNetworkAndTempBytes()

            val categories = mapOf(
                CacheCategory.SONGS to CategoryCacheInfo(
                    category = CacheCategory.SONGS,
                    bytesUsed = songBytes,
                    formattedSize = formatSize(songBytes),
                    maxSizeMb = songMaxMb,
                    quotaBytes = songQuotaBytes
                ),
                CacheCategory.IMAGES to CategoryCacheInfo(
                    category = CacheCategory.IMAGES,
                    bytesUsed = imageBytes,
                    formattedSize = formatSize(imageBytes),
                    maxSizeMb = imageMaxMb,
                    quotaBytes = imageQuotaBytes
                ),
                CacheCategory.CANVAS to CategoryCacheInfo(
                    category = CacheCategory.CANVAS,
                    bytesUsed = canvasBytes,
                    formattedSize = formatSize(canvasBytes),
                    maxSizeMb = CANVAS_TOTAL_QUOTA_MB,
                    quotaBytes = canvasQuotaBytes
                ),
                CacheCategory.NETWORK_TEMP to CategoryCacheInfo(
                    category = CacheCategory.NETWORK_TEMP,
                    bytesUsed = networkTempBytes,
                    formattedSize = formatSize(networkTempBytes),
                    maxSizeMb = 148,
                    quotaBytes = networkTempQuotaBytes
                )
            )

            val totalBytes = songBytes + imageBytes + canvasBytes + networkTempBytes

            _cacheBreakdown.value = CacheBreakdown(
                categories = categories,
                totalBytes = totalBytes,
                formattedTotalSize = formatSize(totalBytes),
                isCalculating = false
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error calculating cache sizes: ${e.message}", e)
            _cacheBreakdown.value = _cacheBreakdown.value.copy(isCalculating = false)
        }
    }

    override suspend fun clearCategory(category: CacheCategory): EmptyResult<DataError.Local> = withContext(Dispatchers.IO) {
        try {
            when (category) {
                CacheCategory.SONGS -> clearSongCacheInternal()
                CacheCategory.IMAGES -> clearImageCacheInternal()
                CacheCategory.CANVAS -> clearCanvasCacheInternal()
                CacheCategory.NETWORK_TEMP -> clearNetworkTempInternal()
            }
            refreshCacheSizes()
            Result.Success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear category $category: ${e.message}", e)
            Result.Error(DataError.Local.UNKNOWN)
        }
    }

    override suspend fun clearAllCaches(): EmptyResult<DataError.Local> = withContext(Dispatchers.IO) {
        try {
            clearSongCacheInternal()
            clearImageCacheInternal()
            clearCanvasCacheInternal()
            clearNetworkTempInternal()

            // Sweep any remaining unmanaged transient files in cache root
            val cacheDir = context.cacheDir
            if (cacheDir != null && cacheDir.exists()) {
                cacheDir.listFiles()?.forEach { file ->
                    if (file.isFile && (shouldDeleteFile(file) || file.name.endsWith(".tmp") || file.name.endsWith(".part"))) {
                        runCatching { file.delete() }
                    }
                }
            }

            refreshCacheSizes()
            Result.Success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear all caches: ${e.message}", e)
            Result.Error(DataError.Local.UNKNOWN)
        }
    }

    private fun clearCanvasCacheInternal() {
        try {
            SongCanvasProvider.clearCache()
            CanvasPlayerResources.clearCache()
            runCatching {
                CanvasArtworkPlaybackCache.init(context)
                CanvasArtworkPlaybackCache.clear()
            }

            val canvasCache = File(context.cacheDir, "canvas_cache")
            if (canvasCache.exists()) {
                deleteDirectory(canvasCache)
            }

            val canvasStreamCache = File(context.cacheDir, "canvas_stream_cache")
            if (canvasStreamCache.exists()) {
                deleteDirectory(canvasStreamCache)
            }

            // Re-initialize playback cache so the directory is ready for subsequent usage
            runCatching { CanvasArtworkPlaybackCache.init(context) }

            Log.d(TAG, "Canvas cache cleared completely")
        } catch (e: Exception) {
            Log.w(TAG, "Canvas cache clear error: ${e.message}")
        }
    }

    private fun clearNetworkTempInternal() {
        NetworkHub.clearHttpCache()
        LyricsCacheManager.clearAll(context)

        val httpCacheDir = File(context.cacheDir, "http_cache_innertube")
        if (httpCacheDir.exists()) {
            deleteDirectory(httpCacheDir)
        }
        val apiCacheDir = File(context.cacheDir, "http_api_cache")
        if (apiCacheDir.exists()) {
            deleteDirectory(apiCacheDir)
        }

        val cacheDir = context.cacheDir
        if (cacheDir != null && cacheDir.exists()) {
            cacheDir.listFiles()?.forEach { file ->
                if (shouldDeleteFile(file)) {
                    file.delete()
                }
            }
            for (subdir in CACHE_SUBDIRS) {
                val dir = File(cacheDir, subdir)
                if (dir.exists()) {
                    deleteDirectory(dir)
                }
            }
        }
        Log.d(TAG, "Network and temp cache cleared")
    }

    override suspend fun clearOldCache(): EmptyResult<DataError.Local> = withContext(Dispatchers.IO) {
        try {
            var deletedCount = 0
            var freedBytes = 0L

            val cacheDir = context.cacheDir
            if (cacheDir != null && cacheDir.exists()) {
                val files = cacheDir.listFiles()
                if (files != null) {
                    for (file in files) {
                        if (shouldDeleteFile(file)) {
                            val size = file.length()
                            if (file.delete()) {
                                deletedCount++
                                freedBytes += size
                            }
                        }
                    }
                }

                for (subdir in CACHE_SUBDIRS) {
                    val dir = File(cacheDir, subdir)
                    if (dir.exists() && dir.isDirectory) {
                        val dirSize = deleteDirectory(dir)
                        if (dirSize > 0) {
                            deletedCount++
                            freedBytes += dirSize
                        }
                    }
                }
            }

            if (deletedCount > 0) {
                Log.d(TAG, "Startup cache cleanup: deleted $deletedCount files, freed ${formatSize(freedBytes)}")
            }

            // Initial refresh of cache sizes
            refreshCacheSizes()

            Result.Success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Startup cache cleanup failed: ${e.message}", e)
            Result.Error(DataError.Local.UNKNOWN)
        }
    }

    override suspend fun calculateReclaimableBytes(): Long = withContext(Dispatchers.IO) {
        var reclaimable = 0L
        val cacheDirs = listOfNotNull(context.cacheDir, context.externalCacheDir)
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L

        for (cacheDir in cacheDirs) {
            if (!cacheDir.exists()) continue

            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val name = file.name
                    if (TEMP_FILE_PREFIXES.any { name.startsWith(it) } ||
                        name.startsWith("transcode_") ||
                        name.startsWith("share_story_") ||
                        name.startsWith("lyric_share_") ||
                        (name.endsWith(".tmp") && file.lastModified() < cutoff)
                    ) {
                        reclaimable += file.length()
                    }
                }
            }

            for (subdir in CACHE_SUBDIRS) {
                val dir = File(cacheDir, subdir)
                if (dir.exists() && dir.isDirectory) {
                    reclaimable += getDirSize(dir)
                }
            }

            val logsDir = File(cacheDir, "logs")
            if (logsDir.exists() && logsDir.isDirectory) {
                logsDir.listFiles()?.forEach { logFile ->
                    if (logFile.isFile && logFile.lastModified() < cutoff) {
                        reclaimable += logFile.length()
                    }
                }
            }
        }
        reclaimable
    }

    override suspend fun smartTrimStorage(): Long = withContext(Dispatchers.IO) {
        var freedBytes = 0L
        var deletedCount = 0
        val cacheDirs = listOfNotNull(context.cacheDir, context.externalCacheDir)
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L

        for (cacheDir in cacheDirs) {
            if (!cacheDir.exists()) continue

            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val name = file.name
                    if (TEMP_FILE_PREFIXES.any { name.startsWith(it) } ||
                        name.startsWith("transcode_") ||
                        name.startsWith("share_story_") ||
                        name.startsWith("lyric_share_") ||
                        (name.endsWith(".tmp") && file.lastModified() < cutoff)
                    ) {
                        val len = file.length()
                        if (file.delete()) {
                            freedBytes += len
                            deletedCount++
                        }
                    }
                }
            }

            for (subdir in CACHE_SUBDIRS) {
                val dir = File(cacheDir, subdir)
                if (dir.exists() && dir.isDirectory) {
                    val dirSize = deleteDirectory(dir)
                    if (dirSize > 0) {
                        freedBytes += dirSize
                        deletedCount++
                    }
                }
            }

            val logsDir = File(cacheDir, "logs")
            if (logsDir.exists() && logsDir.isDirectory) {
                logsDir.listFiles()?.forEach { logFile ->
                    if (logFile.isFile && logFile.lastModified() < cutoff) {
                        val len = logFile.length()
                        if (logFile.delete()) {
                            freedBytes += len
                            deletedCount++
                        }
                    }
                }
            }
        }

        try {
            SongCanvasProvider.clearCache()
        } catch (_: Exception) {}

        Log.d(TAG, "Storage Smart Trimming completed: removed $deletedCount items, reclaimed ${formatSize(freedBytes)}")
        refreshCacheSizes()
        freedBytes
    }

    override suspend fun autoTrimIfNeeded(): Long = withContext(Dispatchers.IO) {
        var reclaimed = 0L
        reclaimed += smartTrimStorageInternal()
        reclaimed += LyricsCacheManager.trimIfNeeded(context)

        val availBytes = runCatching { StatFs(context.cacheDir.path).availableBytes }
            .getOrDefault(Long.MAX_VALUE)
        val lowStorage = availBytes < LOW_STORAGE_THRESHOLD_BYTES

        // Enforce song cache quota (or 50% of quota on low storage)
        val songMaxMb = prefs.getInt("song_cache_max_size", 256)
        val songCapBytes = resolveEffectiveCapBytes(songMaxMb, availBytes, defaultUnlimitedMaxMb = 2048L)
        val targetSongBytes = if (lowStorage) songCapBytes / 2L else songCapBytes
        reclaimed += trimSimpleCacheToLimit(targetSongBytes)

        // Enforce Canvas cache quota (or 50% on low storage)
        val targetCanvasBytes = if (lowStorage) 64L * 1024L * 1024L else 128L * 1024L * 1024L
        runCatching {
            CanvasArtworkPlaybackCache.init(context)
            reclaimed += CanvasArtworkPlaybackCache.trimToBytes(targetCanvasBytes)
        }

        // On low device storage, also trim image disk cache if over half quota
        if (lowStorage) {
            val imageMaxMb = prefs.getInt("image_cache_max_size", 128)
            val imageCapBytes = resolveEffectiveCapBytes(imageMaxMb, availBytes, defaultUnlimitedMaxMb = 2048L) / 2L
            if (getImageCacheBytes() > imageCapBytes) {
                runCatching {
                    val before = getImageCacheBytes()
                    context.imageLoader.diskCache?.clear()
                    reclaimed += before
                }
            }
        }

        if (reclaimed > 0L) {
            Log.d(TAG, "Auto-trim reclaimed ${formatSize(reclaimed)} (lowStorage=$lowStorage)")
        }
        refreshCacheSizes()
        reclaimed
    }

    private fun smartTrimStorageInternal(): Long {
        var freedBytes = 0L
        val cacheDirs = listOfNotNull(context.cacheDir, context.externalCacheDir)
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L

        for (cacheDir in cacheDirs) {
            if (!cacheDir.exists()) continue
            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val name = file.name
                    if (TEMP_FILE_PREFIXES.any { name.startsWith(it) } ||
                        name.startsWith("transcode_") ||
                        name.startsWith("share_story_") ||
                        name.startsWith("lyric_share_") ||
                        (name.endsWith(".tmp") && file.lastModified() < cutoff)
                    ) {
                        val len = file.length()
                        if (file.delete()) freedBytes += len
                    }
                }
            }
            for (subdir in CACHE_SUBDIRS) {
                val dir = File(cacheDir, subdir)
                if (dir.exists() && dir.isDirectory) {
                    freedBytes += deleteDirectory(dir)
                }
            }
            val logsDir = File(cacheDir, "logs")
            if (logsDir.exists() && logsDir.isDirectory) {
                logsDir.listFiles()?.forEach { logFile ->
                    if (logFile.isFile && logFile.lastModified() < cutoff) {
                        val len = logFile.length()
                        if (logFile.delete()) freedBytes += len
                    }
                }
            }
        }
        return freedBytes
    }

    private fun resolveEffectiveCapBytes(maxSizeMb: Int, availBytes: Long, defaultUnlimitedMaxMb: Long): Long {
        if (maxSizeMb <= 0) {
            val tenPercent = (availBytes / 10L).coerceAtLeast(128L * 1024L * 1024L)
            return minOf(tenPercent, defaultUnlimitedMaxMb * 1024L * 1024L)
        }
        return maxSizeMb.toLong() * 1024L * 1024L
    }

    private fun trimSimpleCacheToLimit(limitBytes: Long): Long {
        return try {
            val simpleCache = simpleCacheProvider.get()
            var currentSpace = simpleCache.cacheSpace
            if (currentSpace <= limitBytes) return 0L

            var reclaimed = 0L
            // Evict oldest spans first by touch timestamp
            val keysByOldest = simpleCache.keys
                .map { key ->
                    val oldestTouch = simpleCache.getCachedSpans(key).minOfOrNull { it.lastTouchTimestamp } ?: Long.MAX_VALUE
                    key to oldestTouch
                }
                .sortedBy { it.second }

            for ((key, _) in keysByOldest) {
                if (currentSpace <= limitBytes) break
                val before = currentSpace
                runCatching { simpleCache.removeResource(key) }
                currentSpace = simpleCache.cacheSpace
                reclaimed += (before - currentSpace).coerceAtLeast(0L)
            }
            reclaimed
        } catch (_: Exception) {
            0L
        }
    }

    @Suppress("DEPRECATION")
    override fun trimMemory(level: Int) {
        try {
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                    level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                    context.imageLoader.memoryCache?.clear()
                    SongCanvasProvider.clearCache()
                    Log.d(TAG, "Cleared in-memory image and canvas caches for critical memory level: $level")
                }
                level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                    level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                    context.imageLoader.memoryCache?.let { memCache ->
                        memCache.trimMemory(level)
                    }
                    Log.d(TAG, "Trimmed in-memory image cache for level: $level")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error trimming memory: ${e.message}")
        }
    }

    // ── Internal Size Computations ───────────────────────────────────────────

    private fun getSongCacheBytes(): Long {
        return try {
            val simpleCache = simpleCacheProvider.get()
            simpleCache.cacheSpace
        } catch (_: Exception) {
            val mediaCacheDir = File(context.cacheDir, "media_cache")
            getDirSize(mediaCacheDir)
        }
    }

    private fun getImageCacheBytes(): Long {
        var size = 0L
        try {
            val coilSize = context.imageLoader.diskCache?.size ?: 0L
            size += coilSize
        } catch (_: Exception) {}

        val imageCacheDir = File(context.cacheDir, "image_cache")
        if (size == 0L && imageCacheDir.exists()) {
            size = getDirSize(imageCacheDir)
        }
        return size
    }

    private fun getCanvasCacheBytes(): Long {
        var size = 0L
        val canvasCache = File(context.cacheDir, "canvas_cache")
        if (canvasCache.exists()) {
            size += getDirSize(canvasCache)
        }
        val canvasStreamCache = File(context.cacheDir, "canvas_stream_cache")
        if (canvasStreamCache.exists()) {
            size += getDirSize(canvasStreamCache)
        }
        return size
    }

    private fun getNetworkAndTempBytes(): Long {
        var size = 0L
        val httpCacheDir = File(context.cacheDir, "http_cache_innertube")
        if (httpCacheDir.exists()) {
            size += getDirSize(httpCacheDir)
        }

        // NetworkHub HTTP API cache
        val apiCacheSize = NetworkHub.getHttpCacheSizeBytes()
        if (apiCacheSize > 0L) {
            size += apiCacheSize
        } else {
            val apiCacheDir = File(context.cacheDir, "http_api_cache")
            if (apiCacheDir.exists()) {
                size += getDirSize(apiCacheDir)
            }
        }

        // Bounded Lyrics disk cache
        size += LyricsCacheManager.sizeBytes(context)

        // Add transient files
        val cacheDir = context.cacheDir
        if (cacheDir != null && cacheDir.exists()) {
            cacheDir.listFiles()?.forEach { file ->
                if (shouldDeleteFile(file)) {
                    size += file.length()
                }
            }
            for (subdir in CACHE_SUBDIRS) {
                val dir = File(cacheDir, subdir)
                if (dir.exists()) {
                    size += getDirSize(dir)
                }
            }
        }
        return size
    }

    // ── Internal Clear Operations ────────────────────────────────────────────

    private fun clearSongCacheInternal() {
        try {
            val simpleCache = simpleCacheProvider.get()
            val keys = simpleCache.keys.toList()
            keys.forEach { key ->
                try {
                    simpleCache.removeResource(key)
                } catch (e: Exception) {
                    Log.w(TAG, "Error removing simpleCache resource $key: ${e.message}")
                }
            }
            Log.d(TAG, "Safe SimpleCache resource clear completed (${keys.size} items)")
        } catch (e: Exception) {
            Log.w(TAG, "SimpleCache keys clear failed, fallback to dir cleanup: ${e.message}")
            val mediaCacheDir = File(context.cacheDir, "media_cache")
            deleteDirectory(mediaCacheDir)
        }
    }

    private suspend fun clearImageCacheInternal() {
        try {
            context.imageLoader.diskCache?.clear()
            context.imageLoader.memoryCache?.clear()
        } catch (e: Exception) {
            Log.w(TAG, "Coil cache clear error: ${e.message}")
        }

        val imageCacheDir = File(context.cacheDir, "image_cache")
        if (imageCacheDir.exists()) {
            deleteDirectory(imageCacheDir)
        }
        Log.d(TAG, "Image cache cleared")
    }

    // ── Helper Utilities ─────────────────────────────────────────────────────

    private fun shouldDeleteFile(file: File?): Boolean {
        if (file == null || !file.isFile) return false
        val name = file.name
        return TEMP_FILE_PREFIXES.any { name.startsWith(it) }
    }

    private fun getDirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.listFiles()?.forEach { file ->
            total += if (file.isDirectory) getDirSize(file) else file.length()
        }
        return total
    }

    private fun deleteDirectory(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var totalSize = 0L
        val files = dir.listFiles()
        if (files != null) {
            for (file in files) {
                if (file.isDirectory) {
                    totalSize += deleteDirectory(file)
                } else {
                    totalSize += file.length()
                    file.delete()
                }
            }
        }
        dir.delete()
        return totalSize
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
