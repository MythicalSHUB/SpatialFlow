package com.codetrio.spatialflow.di

import android.content.Context
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
@OptIn(UnstableApi::class)
object MediaModule {

    @Volatile
    private var dynamicEvictor: DynamicSongCacheEvictor? = null

    fun updateSongCacheLimitMb(context: Context, maxSizeMb: Int) {
        dynamicEvictor?.updateMaxBytes(resolveSongCacheBytes(context.cacheDir, maxSizeMb))
    }

    private fun resolveSongCacheBytes(cacheDir: File, maxSizeMb: Int): Long {
        if (maxSizeMb <= 0) {
            val avail = runCatching { StatFs(cacheDir.path).availableBytes }.getOrDefault(2048L * 1024L * 1024L)
            return (avail / 10L).coerceIn(256L * 1024L * 1024L, 2048L * 1024L * 1024L)
        }
        return maxSizeMb.toLong() * 1024L * 1024L
    }

    @Provides
    @Singleton
    fun provideSimpleCache(@ApplicationContext context: Context): SimpleCache {
        val cacheDir = File(context.cacheDir, "media_cache")
        val prefs = context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
        val maxSizeMb = prefs.getInt("song_cache_max_size", 256)
        val maxSizeBytes = resolveSongCacheBytes(context.cacheDir, maxSizeMb)
        val evictor = DynamicSongCacheEvictor(maxSizeBytes).also { dynamicEvictor = it }
        val databaseProvider = StandaloneDatabaseProvider(context)
        return SimpleCache(cacheDir, evictor, databaseProvider)
    }

    @Provides
    @Singleton
    fun provideHttpDataSourceFactory(): androidx.media3.datasource.okhttp.OkHttpDataSource.Factory {
        val okHttpClient = com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                val host = request.url.host
                val path = request.url.encodedPath
                val reqBuilder = request.newBuilder()

                if (com.codetrio.spatialflow.data.muzo.MuzoAccountManager.isMuzoMediaHost(host, path)) {
                    com.codetrio.spatialflow.data.muzo.MuzoAccountManager
                        .resolveMediaRequestHeaders(request.url.toString())
                        .forEach { (headerName, headerValue) ->
                            if (request.header(headerName) == null) {
                                reqBuilder.header(headerName, headerValue)
                            }
                        }
                }

                val reqUrl = request.url.toString()
                val itxHeaders = com.codetrio.spatialflow.data.innertube.InnerTubeXResolver.headersFor(reqUrl)
                if (!itxHeaders.isNullOrEmpty()) {
                    itxHeaders.forEach { (headerName, headerValue) ->
                        reqBuilder.header(headerName, headerValue)
                    }
                }

                val profiled = if (!itxHeaders.isNullOrEmpty()) {
                    reqBuilder.build()
                } else {
                    com.codetrio.spatialflow.util.StreamClientUtils.applyRequestProfile(reqBuilder, request).build()
                }
                val isMedia = request.url.host.contains("googlevideo.com")
                val startNs = System.nanoTime()
                val response = chain.proceed(profiled)
                val ttfbMs = (System.nanoTime() - startNs) / 1_000_000L
                if (isMedia && response.code == 403) {
                    com.codetrio.spatialflow.data.innertube.InnerTubeXResolver.onRefused(reqUrl)
                    android.util.Log.w("MediaModule", "GoogleVideo rejected media stream with HTTP 403 Forbidden for client=${request.url.queryParameter("c")}")
                }
                com.codetrio.spatialflow.service.StreamingDiagnostics.onHttpResponse(
                    host = request.url.host,
                    code = response.code,
                    protocol = response.protocol.toString(),
                    rangeHeader = profiled.header("Range"),
                    contentRange = response.header("Content-Range"),
                    contentLength = response.header("Content-Length"),
                    ttfbMs = ttfbMs,
                )
                response
            }
            .build()

        return androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(null)
            .setTransferListener(com.codetrio.spatialflow.service.StreamingDiagnostics.transferListener)
    }

    @Provides
    @Singleton
    fun provideCacheDataSourceFactory(
        @ApplicationContext context: Context,
        cache: SimpleCache,
        httpDataSourceFactory: androidx.media3.datasource.okhttp.OkHttpDataSource.Factory
    ): CacheDataSource.Factory {
        val chunkedHttpFactory = com.codetrio.spatialflow.data.innertube.ChunkedRangeDataSource.Factory(
            upstreamFactory = httpDataSourceFactory,
            streamRefresher = { uri -> com.codetrio.spatialflow.data.innertube.InnerTubeXResolver.refreshExpiredStreamSync(uri.toString()) }
        )
        val defaultUpstreamFactory = DefaultDataSource.Factory(context, chunkedHttpFactory)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(defaultUpstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    @Provides
    @Singleton
    fun providePlaybackDataSourceFactory(
        @ApplicationContext context: Context,
        cacheDataSourceFactory: CacheDataSource.Factory,
        httpDataSourceFactory: androidx.media3.datasource.okhttp.OkHttpDataSource.Factory
    ): com.codetrio.spatialflow.data.sourcepool.SchemeRoutingDataSource.Factory {
        val chunkedHttpFactory = com.codetrio.spatialflow.data.innertube.ChunkedRangeDataSource.Factory(
            upstreamFactory = httpDataSourceFactory,
            streamRefresher = { uri -> com.codetrio.spatialflow.data.innertube.InnerTubeXResolver.refreshExpiredStreamSync(uri.toString()) }
        )
        val directFactory = DefaultDataSource.Factory(context, chunkedHttpFactory)
        val deezerFactory = com.codetrio.spatialflow.data.deezer.DeezerDecryptingDataSource.Factory(httpDataSourceFactory)
        val tidalDashFactory = com.codetrio.spatialflow.data.tidal.TidalProgressiveDashDataSource.Factory(
            com.codetrio.spatialflow.data.network.NetworkHub.baseClient
        )
        return com.codetrio.spatialflow.data.sourcepool.SchemeRoutingDataSource.Factory(
            directFactory = directFactory,
            cachedFactory = cacheDataSourceFactory,
            deezerFactory = deezerFactory,
            tidalDashFactory = tidalDashFactory
        )
    }

    @Provides
    @Singleton
    fun provideStreamRepository(@ApplicationContext context: Context): com.codetrio.spatialflow.domain.repository.StreamRepository {
        return com.codetrio.spatialflow.data.repository.InnerTubeStreamRepository(context)
    }
}

@dagger.hilt.EntryPoint
@InstallIn(SingletonComponent::class)
@OptIn(UnstableApi::class)
interface MediaEntryPoint {
    fun cacheDataSourceFactory(): CacheDataSource.Factory
    fun playbackDataSourceFactory(): com.codetrio.spatialflow.data.sourcepool.SchemeRoutingDataSource.Factory
    fun simpleCache(): SimpleCache
    fun streamRepository(): com.codetrio.spatialflow.domain.repository.StreamRepository
}

/**
 * Thread-safe, dynamically resizable [CacheEvictor] wrapping [LeastRecentlyUsedCacheEvictor]
 * so quota changes in Settings take effect immediately without restarting the app.
 */
@OptIn(UnstableApi::class)
internal class DynamicSongCacheEvictor(initialMaxBytes: Long) : CacheEvictor {
    @Volatile
    private var delegate: LeastRecentlyUsedCacheEvictor = LeastRecentlyUsedCacheEvictor(initialMaxBytes)

    fun updateMaxBytes(newMaxBytes: Long) {
        delegate = LeastRecentlyUsedCacheEvictor(newMaxBytes)
    }

    override fun requiresCacheSpanTouches(): Boolean = delegate.requiresCacheSpanTouches()

    override fun onCacheInitialized() = delegate.onCacheInitialized()

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        delegate.onStartFile(cache, key, position, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        delegate.onSpanAdded(cache, span)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        delegate.onSpanRemoved(cache, span)
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        delegate.onSpanTouched(cache, oldSpan, newSpan)
    }
}
