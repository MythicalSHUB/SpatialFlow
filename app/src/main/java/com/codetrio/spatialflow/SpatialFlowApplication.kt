package com.codetrio.spatialflow

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import android.os.StatFs
import com.codetrio.spatialflow.data.innertube.InnerTubeBase
import com.codetrio.spatialflow.data.innertube.InnerTubeXResolver
import com.codetrio.spatialflow.data.innertube.YtmRegionManager
import com.codetrio.spatialflow.domain.repository.LocalCacheDataSource
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtworkPlaybackCache
import com.google.android.material.color.DynamicColors
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SpatialFlowApplication : Application(), ImageLoaderFactory {

    companion object {
        private const val KEY_DEFAULTS_MIGRATION_VERSION = "defaults_migration_version"
        private const val CURRENT_DEFAULTS_MIGRATION_VERSION = 1

        lateinit var instance: SpatialFlowApplication
            private set
    }

    @Inject
    lateinit var localCacheDataSource: LocalCacheDataSource

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)


    private var cachedImageLoader: ImageLoader? = null

    override fun newImageLoader(): ImageLoader {
        return cachedImageLoader ?: synchronized(this) {
            cachedImageLoader ?: ImageLoader.Builder(this)
                .okHttpClient { com.codetrio.spatialflow.data.network.NetworkHub.imageClient }
                .memoryCache {
                    MemoryCache.Builder(this)
                        .maxSizePercent(0.18) // Balanced 18% memory cache quota to reduce RAM footprint & GC pressure
                        .strongReferencesEnabled(true)
                        .weakReferencesEnabled(true)
                        .build()
                }
                .diskCache {
                    val prefs = getSharedPreferences("AppSettings", MODE_PRIVATE)
                    val maxSizeMb = prefs.getInt("image_cache_max_size", 128)
                    val cacheDir = this.cacheDir.resolve("image_cache")
                    val maxSizeBytes = if (maxSizeMb <= 0) {
                        val avail = runCatching { StatFs(this.cacheDir.path).availableBytes }.getOrDefault(1024L * 1024L * 1024L)
                        (avail / 10L).coerceIn(128L * 1024L * 1024L, 2048L * 1024L * 1024L)
                    } else {
                        maxSizeMb.toLong() * 1024L * 1024L
                    }
                    DiskCache.Builder()
                        .directory(cacheDir)
                        .maxSizeBytes(maxSizeBytes)
                        .build()
                }
                .components {
                    add(com.codetrio.spatialflow.util.AudioArtworkFetcher.Factory(this@SpatialFlowApplication))
                    add(com.codetrio.spatialflow.util.AudioArtworkFetcher.Keyer())
                    add(com.codetrio.spatialflow.util.AudioArtworkFetcher.SongItemMapper())
                    add(com.codetrio.spatialflow.util.AudioArtworkFetcher.SongItemKeyer())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        add(coil.decode.ImageDecoderDecoder.Factory())
                    } else {
                        add(coil.decode.GifDecoder.Factory())
                    }
                }
                .crossfade(200) // Fast 200ms crossfade transition
                .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) // Zero-copy GPU bitmaps on Android P+
                .allowRgb565(false)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .networkCachePolicy(CachePolicy.ENABLED)
                .build().also { cachedImageLoader = it }
        }
    }

    @SuppressLint("VisibleForTests")
    override fun onCreate() {
        // Initialize global crash interceptor to catch any unexpected errors
        com.codetrio.spatialflow.util.CrashHandler.init(this)

        super.onCreate()
        instance = this

        val prefs = getSharedPreferences("AppSettings", MODE_PRIVATE)
        applyUpdateDefaultsMigration(prefs)

        com.codetrio.spatialflow.data.network.NetworkHub.init(this)

        // Early safe Google Cast / Media3 Cast initialization (minSdk 25+ & GMS-safe)
        com.codetrio.spatialflow.service.cast.CastManager.initializeApp(this)

        // Proactive Initialization: Connect localized persistence cache to high-speed networking engine
        com.codetrio.spatialflow.data.innertube.YtmRegionManager.init(this)
        com.codetrio.spatialflow.data.sourcepool.adaptive.AdaptiveEndpointRegistry.init(this)
        com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager.init(this)
        com.codetrio.spatialflow.data.muzo.MuzoAccountManager.init(this)

        // Offload blocking disk/dictionary/WorkManager startup tasks off the main thread
        applicationScope.launch {
            runCatching {
                com.codetrio.spatialflow.data.muzocloud.MuzoCloudClient.init(this@SpatialFlowApplication)
                com.codetrio.spatialflow.data.muzocloud.MuzoChatNotificationManager.start(this@SpatialFlowApplication)
                com.codetrio.spatialflow.data.muzocloud.MuzoRealtimeClient.connectIfAuthenticated()
            }
            runCatching { com.codetrio.spatialflow.util.SongDownloader.cancelOrphanedNotifications(this@SpatialFlowApplication) }
            runCatching { CanvasArtworkPlaybackCache.init(this@SpatialFlowApplication) }
            runCatching { com.codetrio.spatialflow.data.lyrics.JapaneseLanguagePackManager.initialize(this@SpatialFlowApplication) }
            runCatching { com.codetrio.spatialflow.update.UpdateCheckWorker.schedulePeriodicCheck(this@SpatialFlowApplication) }
        }

        // FFmpeg loads lazily on first export/transcode rather than spawning a native process at cold start
        
        // Initialize global theme mode
        val isDarkMode = prefs.getBoolean("dark_mode", true)
        AppCompatDelegate.setDefaultNightMode(
            if (isDarkMode) AppCompatDelegate.MODE_NIGHT_YES 
            else AppCompatDelegate.MODE_NIGHT_NO
        )

        // Apply dynamic colors to all activities
        DynamicColors.applyToActivitiesIfAvailable(this)

        // Unified InnerTubeX Base initialization (session, region, cipher, extractor, PO tokens)
        try {
            val app = this
            val webViewSupported by lazy { runCatching { android.webkit.CookieManager.getInstance() }.isSuccess }
            val poTokens = com.codetrio.spatialflow.data.innertube.potoken.PoTokenGenerator(
                createMinter = { com.codetrio.spatialflow.data.innertube.potoken.PoTokenWebView.getNewPoTokenGenerator(app) },
                available = { webViewSupported },
            )
            InnerTubeBase.init(
                context = app,
                poTokenProvider = poTokens.asTokenProvider(),
            )
        } catch (e: Throwable) {
            Log.w("SpatialFlowApp", "Failed to init InnerTubeBase: ${e.message}")
        }
        // Background Warm-up: Pre-resolve hot DNS hosts and warm HTTP/2+TLS sockets
        com.codetrio.spatialflow.data.network.NetworkHub.preWarmHotHosts()

        // Clean up old temp files and enforce cache quotas on app start + schedule 24h auto-trim
        applicationScope.launch {
            try {
                com.codetrio.spatialflow.data.cache.CacheAutoTrimWorker.schedulePeriodicTrim(this@SpatialFlowApplication)
                val appPrefs = getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
                com.codetrio.spatialflow.data.backup.AutoBackupWorker.schedule(
                    context = this@SpatialFlowApplication,
                    enabled = appPrefs.getBoolean("auto_backup_enabled", true),
                    freq = appPrefs.getString("auto_backup_freq", "weekly") ?: "weekly"
                )
                if (appPrefs.getBoolean("smart_trim_on_startup", true)) {
                    localCacheDataSource.autoTrimIfNeeded()
                } else {
                    localCacheDataSource.clearOldCache()
                }
            } catch (e: Throwable) {
                Log.w("SpatialFlowApp", "Startup smart trimming error: ${e.message}")
            }
        }

        // Pre-warm Source Pool leased accounts (Qobuz Hi-Res, Tidal, Deezer) for zero-latency lossless resolution
        applicationScope.launch {
            try {
                com.codetrio.spatialflow.data.sourcepool.SourcePoolAccountManager.refreshIfNeeded(this@SpatialFlowApplication)
            } catch (e: Throwable) {
                Log.w("SpatialFlowApp", "Failed to pre-warm source pool accounts: ${e.message}")
            }
        }
    }

    private fun applyUpdateDefaultsMigration(prefs: SharedPreferences) {
        if (prefs.getInt(KEY_DEFAULTS_MIGRATION_VERSION, 0) >= CURRENT_DEFAULTS_MIGRATION_VERSION) return
        prefs.edit {
            putBoolean("volume_normalization_enabled", true)
            putFloat("target_lufs", -11f) // "Loud" preset
            putBoolean("dolby_atmos_enabled", false)
            putString("download_audio_format", "FLAC")
            putString("download_audio_quality", "High")
            putBoolean("community_playlist_canvas", false)
            putBoolean("force_high_refresh_rate", true)
            putString("artwork_display_style", "always_immersive")
            putBoolean("auto_backup_enabled", true)
            putString("auto_backup_freq", "weekly")
            putInt(KEY_DEFAULTS_MIGRATION_VERSION, CURRENT_DEFAULTS_MIGRATION_VERSION)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::localCacheDataSource.isInitialized) {
            localCacheDataSource.trimMemory(level)
        }
    }
}
