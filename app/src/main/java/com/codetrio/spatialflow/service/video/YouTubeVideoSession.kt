package com.codetrio.spatialflow.service.video

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.math.abs

// Drift synchronization thresholds
private const val HardSyncMs = 1_200L
private const val SettledMs = 40L
private const val CatchUpMs = 2_500f
private const val MaxNudge = 0.12f
private const val SeekGiveUpMs = 9_000L
private const val MaxLeadMs = 3_000L

// Session linger window: allows seamless handover between MiniPlayer, background canvas, and full screen
private const val LingerMs = 1_500L

// Balanced buffering for smooth 60FPS & high-resolution (1080p60 / 1440p / 4K) playback
private const val MinBufferMs = 15_000
private const val MaxBufferMs = 45_000
private const val BufferToStartMs = 1_200
private const val BufferToResumeMs = 2_000

private val ManifestUri: Uri = Uri.parse("https://www.youtube.com/spatialflow-video.mpd")

/**
 * Dedicated thread for video decoding operations.
 * ExoPlayer building, source preparation, and surface swapping never block the UI thread.
 */
object YouTubeVideoThread {
    val handler: Handler by lazy { Handler(HandlerThread("YouTubeVideo").apply { start() }.looper) }
}

/**
 * Shared HTTP client for high-throughput video streaming, backed by [NetworkHub].
 */
object YouTubeVideoHttp {
    val client: OkHttpClient by lazy {
        com.codetrio.spatialflow.data.network.NetworkHub.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * Decoupled, lifecycle-independent YouTube Video Session.
 * Manages ExoPlayer on a background HandlerThread and supports zero-buffering SurfaceTexture
 * attachment/detachment when transitioning between views.
 */
@Stable
@OptIn(UnstableApi::class)
class YouTubeVideoSession internal constructor(context: Context, val videoId: String) {
    var hasFrame by mutableStateOf(false)
        private set

    var isStalled by mutableStateOf(false)
        private set

    var playingShortSide by mutableIntStateOf(0)
        private set

    var aspect by mutableFloatStateOf(0f)
        private set

    var failures by mutableIntStateOf(0)
        private set

    var sizes by mutableStateOf(emptyList<Int>())
        private set

    var loaded: VideoStreams? = null
        private set

    private val appContext = context.applicationContext
    private val handler = YouTubeVideoThread.handler
    private val main = Handler(Looper.getMainLooper())

    private var player: ExoPlayer? = null
    private val textures = ArrayList<SurfaceTexture>()
    private val surfaces = HashMap<SurfaceTexture, Surface>()
    private var owner: SurfaceTexture? = null

    @Volatile
    var frameSurface: Surface? = null
        private set

    private var streams: VideoStreams? = null
    private var quality = VideoQuality.AUTO
    private var autoCap = 1080
    private var wholeFileSide = 0
    private var loadedFamily: List<VideoTrack>? = null
    private var seekStartedAt = 0L
    private var seekLatencyMs = 600.0
    private var speed = 1f
    @Volatile
    private var desiredPlaying = false
    private var released = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && seekStartedAt != 0L) {
                val took = SystemClock.elapsedRealtime() - seekStartedAt
                seekLatencyMs = seekLatencyMs * 0.6 + took * 0.4
                seekStartedAt = 0L
            }
            publishStall()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = publishStall()

        override fun onRenderedFirstFrame() {
            main.post { hasFrame = true }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width <= 0 || videoSize.height <= 0) return
            val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            val side = minOf(videoSize.width, videoSize.height)
            main.post {
                aspect = ratio
                playingShortSide = side
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            main.post { failures += 1 }
        }
    }

    fun load(streams: VideoStreams, quality: VideoQuality, autoCap: Int, startMs: Long) {
        if (loaded == streams) return
        loaded = streams
        sizes = streams.sizes
        hasFrame = false
        failures = 0
        handler.post {
            if (released) return@post
            this.streams = streams
            this.quality = quality
            this.autoCap = autoCap
            val p = player ?: buildPlayer().also { player = it }
            owner?.let { surfaces[it] }?.let { p.setVideoSurface(it) }
            applyQuality(p)
            seekStartedAt = SystemClock.elapsedRealtime()
            p.playWhenReady = desiredPlaying
            p.setMediaSource(mediaSourceFor(streams), startMs.coerceAtLeast(0L))
            p.prepare()
        }
    }

    fun setQuality(quality: VideoQuality, autoCap: Int) = handler.post {
        if (released || (this.quality == quality && this.autoCap == autoCap)) return@post
        this.quality = quality
        this.autoCap = autoCap
        val p = player ?: return@post
        applyQuality(p)
        val s = streams ?: return@post
        val otherFamily = s.tracksFor(capShortSide()) !== loadedFamily
        if (otherFamily || (wholeFileSide != 0 && s.trackFor(capShortSide())?.shortSide != wholeFileSide)) {
            seekStartedAt = SystemClock.elapsedRealtime()
            p.setMediaSource(mediaSourceFor(s), p.currentPosition)
            p.prepare()
        }
    }

    fun sync(targetMs: Long?, songSpeed: Float, playing: Boolean) {
        desiredPlaying = playing
        val sampledAt = SystemClock.elapsedRealtime()
        handler.post { syncNow(targetMs, songSpeed, playing, sampledAt) }
    }

    fun attach(texture: SurfaceTexture) = handler.post {
        if (released || texture in textures) return@post
        textures.add(texture)
        surfaces[texture] = Surface(texture)
        showOn(texture)
    }

    fun detach(texture: SurfaceTexture, onFreed: () -> Unit) = handler.post {
        textures.remove(texture)
        val surface = surfaces.remove(texture)
        if (owner === texture) {
            val next = textures.lastOrNull()
            if (next != null) showOn(next) else {
                surface?.let { player?.clearVideoSurface(it) }
                owner = null
                frameSurface = null
            }
        }
        surface?.release()
        main.post(onFreed)
    }

    private fun showOn(texture: SurfaceTexture) {
        owner = texture
        frameSurface = surfaces[texture]
        surfaces[texture]?.let { player?.setVideoSurface(it) }
    }

    internal fun release() = handler.post {
        released = true
        frameSurface = null
        player?.removeListener(listener)
        player?.release()
        player = null
        surfaces.values.forEach { it.release() }
        surfaces.clear()
        textures.clear()
        owner = null
    }

    private fun buildPlayer(): ExoPlayer =
        ExoPlayer.Builder(appContext)
            .setLooper(handler.looper)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(MinBufferMs, MaxBufferMs, BufferToStartMs, BufferToResumeMs)
                    .build()
            )
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                owner?.let { surfaces[it] }?.let(::setVideoSurface)
                addListener(listener)
            }

    private fun capShortSide() = if (quality == VideoQuality.AUTO) autoCap else quality.shortSide

    private fun applyQuality(p: ExoPlayer) {
        val s = streams ?: return
        val cap = capShortSide()
        val landscape = s.tracks.lastOrNull()?.let { it.width >= it.height } ?: true
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(if (landscape) Int.MAX_VALUE else cap, if (landscape) cap else Int.MAX_VALUE)
            .setForceHighestSupportedBitrate(quality != VideoQuality.AUTO)
            .build()
    }

    private fun mediaSourceFor(s: VideoStreams): MediaSource {
        val rawHttp = OkHttpDataSource.Factory(YouTubeVideoHttp.client).setDefaultRequestProperties(s.headers)
        val dataSource = com.codetrio.spatialflow.data.innertube.ChunkedRangeDataSource.Factory(
            upstreamFactory = rawHttp,
            chunkBytes = 256 * 1024L
        )
        val family = s.tracksFor(capShortSide())
        loadedFamily = family
        val manifest = VideoDash.manifest(family, s.durationMs)?.let { xml ->
            runCatching { DashManifestParser().parse(ManifestUri, xml.byteInputStream()) }.getOrNull()
        }
        if (manifest != null) {
            wholeFileSide = 0
            val item = MediaItem.Builder().setUri(ManifestUri).setMimeType(MimeTypes.APPLICATION_MPD).build()
            return DashMediaSource.Factory(dataSource).createMediaSource(manifest, item)
        }
        val track = s.trackFor(capShortSide()) ?: s.tracks.first()
        wholeFileSide = track.shortSide
        return ProgressiveMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(track.url))
    }

    private fun syncNow(targetMs: Long?, songSpeed: Float, playing: Boolean, sampledAt: Long) {
        val p = player ?: return
        if (p.playWhenReady != playing) p.playWhenReady = playing
        val duration = p.duration
        if (targetMs == null || duration <= 0L) {
            setSpeed(p, songSpeed)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val expected = targetMs + if (playing) ((now - sampledAt) * songSpeed).toLong() else 0L
        if (expected !in 0..duration) {
            setSpeed(p, songSpeed)
            return
        }
        if (p.playbackState == Player.STATE_BUFFERING) {
            if (seekStartedAt != 0L && now - seekStartedAt > SeekGiveUpMs) seekStartedAt = 0L
            return
        }
        val drift = p.currentPosition - expected
        if (abs(drift) > HardSyncMs) {
            val lead = if (playing) (seekLatencyMs * songSpeed).toLong().coerceIn(0L, MaxLeadMs) else 0L
            seekStartedAt = now
            p.seekTo((expected + lead).coerceAtMost(duration - 1L))
            setSpeed(p, songSpeed)
            return
        }
        val nudge = if (!playing || abs(drift) < SettledMs) 0f else (-drift / CatchUpMs).coerceIn(-MaxNudge, MaxNudge)
        setSpeed(p, songSpeed * (1f + nudge))
    }

    private fun setSpeed(p: ExoPlayer, value: Float) {
        if (abs(value - speed) < 0.004f) return
        speed = value
        p.setPlaybackSpeed(value)
    }

    private fun publishStall() {
        val p = player ?: return
        val stalled = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING
        main.post { isStalled = stalled }
    }
}

/**
 * Singleton pool maintaining active and lingering YouTubeVideoSession instances.
 */
object YouTubeVideoSessions {
    private class Entry(val session: YouTubeVideoSession) {
        var users = 0
        var pendingRelease: Runnable? = null
    }

    private val entries = HashMap<String, Entry>()
    private val main = Handler(Looper.getMainLooper())

    fun acquire(context: Context, videoId: String): YouTubeVideoSession {
        entries.entries.removeAll { (id, other) ->
            val idle = id != videoId && other.users == 0
            if (idle) {
                other.pendingRelease?.let(main::removeCallbacks)
                other.session.release()
            }
            idle
        }
        val entry = entries.getOrPut(videoId) { Entry(YouTubeVideoSession(context, videoId)) }
        entry.pendingRelease?.let(main::removeCallbacks)
        entry.pendingRelease = null
        entry.users += 1
        return entry.session
    }

    fun release(session: YouTubeVideoSession) {
        val entry = entries[session.videoId]?.takeIf { it.session === session } ?: return
        entry.users -= 1
        if (entry.users > 0) return
        val drop = Runnable {
            if (entry.users == 0 && entries[session.videoId] === entry) {
                entries.remove(session.videoId)
                session.release()
            }
        }
        entry.pendingRelease = drop
        main.postDelayed(drop, LingerMs)
    }
}

@Composable
fun rememberYouTubeVideoSession(videoId: String): YouTubeVideoSession {
    val context = LocalContext.current
    val session = remember(videoId) { YouTubeVideoSessions.acquire(context, videoId) }
    DisposableEffect(session) { onDispose { YouTubeVideoSessions.release(session) } }
    return session
}

class VideoTexture(
    private val session: YouTubeVideoSession,
    private val onSurfaceReadyOrResized: () -> Unit = {}
) : TextureView.SurfaceTextureListener {
    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        session.attach(texture)
        onSurfaceReadyOrResized()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        session.detach(texture) { texture.release() }
        return false
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        onSurfaceReadyOrResized()
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

internal fun computeVideoTransformScales(
    viewWidth: Float,
    viewHeight: Float,
    videoAspect: Float,
    contentScale: ContentScale
): Pair<Float, Float> {
    if (viewWidth <= 0f || viewHeight <= 0f || videoAspect <= 0f) return 1f to 1f
    val viewAspect = viewWidth / viewHeight
    if (abs(viewAspect - videoAspect) < 0.002f) return 1f to 1f
    return when (contentScale) {
        ContentScale.FillBounds -> 1f to 1f
        ContentScale.Crop -> if (videoAspect > viewAspect) {
            (videoAspect / viewAspect) to 1f
        } else {
            1f to (viewAspect / videoAspect)
        }
        else -> if (videoAspect > viewAspect) {
            1f to (viewAspect / videoAspect)
        } else {
            (videoAspect / viewAspect) to 1f
        }
    }
}

private fun applyVideoTransform(
    view: TextureView,
    videoAspect: Float,
    contentScale: ContentScale
) {
    val vw = view.width.toFloat()
    val vh = view.height.toFloat()
    if (vw <= 0f || vh <= 0f) return
    val (sx, sy) = computeVideoTransformScales(vw, vh, videoAspect, contentScale)
    val matrix = Matrix().apply {
        setScale(sx, sy, vw / 2f, vh / 2f)
    }
    view.setTransform(matrix)
}

@Composable
fun VideoSurface(
    session: YouTubeVideoSession,
    modifier: Modifier = Modifier,
    videoAspectRatio: Float = 16f / 9f,
    contentScale: ContentScale = ContentScale.Fit
) {
    val latestAspect = androidx.compose.runtime.rememberUpdatedState(videoAspectRatio)
    val latestScale = androidx.compose.runtime.rememberUpdatedState(contentScale)

    // Key on session so switching tracks always binds a fresh TextureView surface to the new session.
    key(session) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    surfaceTextureListener = VideoTexture(session) {
                        applyVideoTransform(this, latestAspect.value, latestScale.value)
                    }
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        applyVideoTransform(v as TextureView, latestAspect.value, latestScale.value)
                    }
                }
            },
            update = { view ->
                if (view.isAvailable) {
                    view.surfaceTexture?.let { session.attach(it) }
                }
                applyVideoTransform(view, videoAspectRatio, contentScale)
            },
            modifier = modifier
        )
    }
}
