package com.codetrio.spatialflow.data.lyrics.engine

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.util.LruCache
import androidx.core.content.edit
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.data.lyrics.TrackMetadata
import com.google.gson.Gson
import java.io.File
import java.security.MessageDigest

/**
 * Three-tier bounded cache for lyrics results:
 * 1. Shared Memory (LruCache) — instant
 * 2. Bounded Disk LRU (individual atomic JSON files in cacheDir/lyrics_cache, max 16 MB / 500 tracks)
 * 3. Negative cache with TTL — prevents hammering providers for missing lyrics
 */
class LyricsCacheManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val cacheDir: File = File(appContext.cacheDir, CACHE_DIR_NAME)
    private val negativePrefs: SharedPreferences = appContext
        .getSharedPreferences(PREF_NEGATIVE, Context.MODE_PRIVATE)
    private val gson: Gson = sharedGson

    init {
        migrateLegacyPrefsOnce(appContext)
    }

    companion object {
        private const val TAG = "LyricsCacheManager"
        private const val CACHE_DIR_NAME = "lyrics_cache"
        private const val LEGACY_PREF_NAME = "lyrics_cache_v2"
        private const val PREF_NEGATIVE = "lyrics_negative_cache"
        private const val MEMORY_CACHE_SIZE = 64
        internal const val MAX_DISK_BYTES = 16L * 1024L * 1024L // 16 MB
        internal const val MAX_DISK_ENTRIES = 500
        private const val NEGATIVE_CACHE_TTL_MS = 30L * 60L * 1000L // 30 minutes
        private const val MAX_NEGATIVE_ENTRIES = 250

        private val sharedGson = Gson()
        private val sharedMemoryCache: LruCache<String, LyricsResult> = LruCache(MEMORY_CACHE_SIZE)
        private val diskLock = Any()

        @Volatile
        private var legacyCleaned = false

        private fun migrateLegacyPrefsOnce(context: Context) {
            if (legacyCleaned) return
            synchronized(diskLock) {
                if (legacyCleaned) return
                legacyCleaned = true
                runCatching {
                    val legacy = context.getSharedPreferences(LEGACY_PREF_NAME, Context.MODE_PRIVATE)
                    if (legacy.all.isNotEmpty()) {
                        legacy.edit { clear() }
                    }
                    val legacyFile = File(context.applicationInfo.dataDir, "shared_prefs/$LEGACY_PREF_NAME.xml")
                    if (legacyFile.exists()) {
                        legacyFile.delete()
                    }
                }
            }
        }

        private fun keyToFileName(key: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return "$digest.json"
        }

        fun sizeBytes(context: Context): Long {
            val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
            if (!dir.exists() || !dir.isDirectory) return 0L
            return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        }

        fun clearAll(context: Context) {
            sharedMemoryCache.evictAll()
            synchronized(diskLock) {
                val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { runCatching { it.delete() } }
                }
                runCatching {
                    context.applicationContext
                        .getSharedPreferences(PREF_NEGATIVE, Context.MODE_PRIVATE)
                        .edit { clear() }
                }
            }
        }

        fun trimIfNeeded(
            context: Context,
            maxBytes: Long = MAX_DISK_BYTES,
            maxEntries: Int = MAX_DISK_ENTRIES
        ): Long {
            val appCtx = context.applicationContext
            pruneExpiredNegative(appCtx)
            val dir = File(appCtx.cacheDir, CACHE_DIR_NAME)
            if (!dir.exists() || !dir.isDirectory) return 0L

            var freed = 0L
            synchronized(diskLock) {
                val files = dir.listFiles()
                    ?.filter { it.isFile }
                    ?.sortedBy { it.lastModified() }
                    ?.toMutableList()
                    ?: return 0L

                // Always sweep orphaned temp files first
                val iterator = files.iterator()
                while (iterator.hasNext()) {
                    val f = iterator.next()
                    if (f.name.endsWith(".tmp")) {
                        val len = f.length()
                        if (f.delete()) freed += len
                        iterator.remove()
                    }
                }

                var totalBytes = files.sumOf { it.length() }
                while ((files.size > maxEntries || totalBytes > maxBytes) && files.isNotEmpty()) {
                    val oldest = files.removeAt(0)
                    val len = oldest.length()
                    if (oldest.delete()) {
                        totalBytes -= len
                        freed += len
                    }
                }
            }
            return freed
        }

        private fun pruneExpiredNegative(context: Context) {
            runCatching {
                val prefs = context.getSharedPreferences(PREF_NEGATIVE, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val all = prefs.all
                if (all.isEmpty()) return
                val expiredKeys = all.entries.mapNotNull { (k, v) ->
                    val ts = (v as? Long) ?: return@mapNotNull k
                    if (now - ts > NEGATIVE_CACHE_TTL_MS) k else null
                }
                val overflowKeys = if (all.size - expiredKeys.size > MAX_NEGATIVE_ENTRIES) {
                    all.entries
                        .filter { it.key !in expiredKeys }
                        .sortedBy { (it.value as? Long) ?: 0L }
                        .take(all.size - expiredKeys.size - MAX_NEGATIVE_ENTRIES)
                        .map { it.key }
                } else emptyList()

                if (expiredKeys.isNotEmpty() || overflowKeys.isNotEmpty()) {
                    prefs.edit {
                        expiredKeys.forEach { remove(it) }
                        overflowKeys.forEach { remove(it) }
                    }
                }
            }
        }
    }

    /**
     * Get cached lyrics result for a track.
     * Returns null if not cached.
     */
    fun get(track: TrackMetadata): LyricsResult? {
        val key = track.getCacheKey()

        // 1. Check memory first
        sharedMemoryCache.get(key)?.let { memResult ->
            Log.d(TAG, "Memory cache hit for: $key")
            return memResult
        }

        // 2. Check disk LRU
        val file = File(cacheDir, keyToFileName(key))
        val json = synchronized(diskLock) {
            if (!file.isFile || file.length() <= 0L) return@synchronized null
            runCatching {
                file.setLastModified(System.currentTimeMillis())
                file.readText()
            }.getOrNull()
        } ?: return null

        return try {
            val diskResult = gson.fromJson(json, LyricsResult::class.java)
            if (diskResult != null && diskResult.hasLyrics()) {
                sharedMemoryCache.put(key, diskResult)
                Log.d(TAG, "Disk cache hit for: $key")
                diskResult
            } else {
                synchronized(diskLock) { runCatching { file.delete() } }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to deserialize cache: ${e.message}")
            synchronized(diskLock) { runCatching { file.delete() } }
            null
        }
    }

    /**
     * Store a lyrics result in cache (both memory and bounded disk LRU).
     */
    fun put(track: TrackMetadata, result: LyricsResult?) {
        val key = track.getCacheKey()
        if (result == null || !result.hasLyrics()) return

        sharedMemoryCache.put(key, result)
        try {
            val json = gson.toJson(result)
            val target = File(cacheDir, keyToFileName(key))
            synchronized(diskLock) {
                if (!cacheDir.exists()) cacheDir.mkdirs()
                val tmp = File(cacheDir, "${target.name}.tmp")
                tmp.writeText(json)
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            }
            trimIfNeeded(appContext)
            Log.d(TAG, "Cached result for: $key (provider=${result.providerName})")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to serialize cache: ${e.message}")
        }

        clearNegativeCache(key)
    }

    /**
     * Check if negative cache is active for this track (search already failed recently).
     */
    fun isNegativeCacheActive(track: TrackMetadata): Boolean {
        val key = track.getCacheKey()
        val timestamp = negativePrefs.getLong(key, 0)
        if (timestamp <= 0) return false

        val age = System.currentTimeMillis() - timestamp
        if (age > NEGATIVE_CACHE_TTL_MS) {
            negativePrefs.edit { remove(key) }
            Log.d(TAG, "Negative cache expired for: $key")
            return false
        }

        Log.d(TAG, "Negative cache active for: $key (age=${age / 1000}s)")
        return true
    }

    /**
     * Mark a track as "no lyrics found" in negative cache.
     */
    fun putNegative(track: TrackMetadata) {
        val key = track.getCacheKey()
        negativePrefs.edit { putLong(key, System.currentTimeMillis()) }
        if (negativePrefs.all.size > MAX_NEGATIVE_ENTRIES) {
            pruneExpiredNegative(appContext)
        }
        Log.d(TAG, "Negative cache set for: $key")
    }

    /**
     * Clear negative cache for a specific track (used by Retry).
     */
    fun clearNegativeCache(key: String) {
        negativePrefs.edit { remove(key) }
    }

    /**
     * Evict a specific track from cache (for forcing re-fetch).
     */
    fun evict(track: TrackMetadata) {
        val key = track.getCacheKey()
        sharedMemoryCache.remove(key)
        val target = File(cacheDir, keyToFileName(key))
        synchronized(diskLock) {
            runCatching { target.delete() }
        }
        negativePrefs.edit { remove(key) }
        Log.d(TAG, "Evicted cache for: $key")
    }
}
