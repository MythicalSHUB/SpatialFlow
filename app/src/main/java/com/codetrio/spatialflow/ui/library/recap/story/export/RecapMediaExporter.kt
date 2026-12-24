package com.codetrio.spatialflow.ui.library.recap.story.export

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.ui.library.recap.story.components.LocalRecapPreloadedArt
import com.codetrio.spatialflow.ui.library.recap.story.components.LocalRecapWorkingUrls
import com.codetrio.spatialflow.ui.library.recap.story.data.ListeningRecapData
import com.codetrio.spatialflow.ui.library.recap.story.model.RecapScene
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.scenes.RecapStoryStage
import com.codetrio.spatialflow.ui.library.recap.story.scenes.findTransitionWindow
import com.codetrio.spatialflow.ui.library.recap.story.shaders.LocalRecapExportRippleFrame
import com.codetrio.spatialflow.ui.library.recap.story.shaders.renderRippleFrameBitmap
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapPalette
import com.codetrio.spatialflow.ui.player.share.export.VideoFrameRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Exports the exact 13-scene Music Recap deterministically using SpatialFlow's
 * existing [VideoFrameRenderer]:
 * - [exportSlidePng]: 1080x1920 PNG of ANY slide (including AGSL/OpenGL layers, zero chrome).
 * - [exportFinalCardPng]: convenience wrapper delegating to [exportSlidePng] for Scene 13.
 * - [exportRecapMp4]: 1080x1920 **60.000 fps** H.264 MP4 synced to [RecapScene.TOTAL_DURATION_MS].
 */
object RecapMediaExporter {

    private const val PNG_WIDTH = 1080
    private const val PNG_HEIGHT = 1920
    const val MP4_WIDTH = 1080
    const val MP4_HEIGHT = 1920
    const val MP4_FPS = 60
    private const val MP4_BITRATE = 12_000_000
    private const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val TIMEOUT_US = 10_000L
    private const val EGL_RECORDABLE_ANDROID = 0x3142

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    suspend fun exportSlidePng(
        context: Context,
        offscreenHost: ViewGroup,
        data: ListeningRecapData,
        palette: RecapPalette,
        scene: RecapScene,
        captureTimeMs: Long,
        workingUrls: Map<String, String> = emptyMap(),
        onProgress: (progress: Float, stage: String) -> Unit = { _, _ -> }
    ): Uri {
        val clampedTimeMs = captureTimeMs.coerceIn(0L, RecapScene.TOTAL_DURATION_MS)
        onProgress(0.12f, "Loading artwork...")
        val preloaded = preloadAllArtworkBitmaps(context, data, sizePx = 1280, workingUrls = workingUrls)

        // On API 25–32, pre-render OpenGL ES 3.0 ring shader into an offscreen EGL14 pbuffer
        // so saved Slide 5 PNGs contain the exact high-precision anti-aliased rings (never blank).
        val window = findTransitionWindow(clampedTimeMs)
        val rippleVisible = scene == RecapScene.StatementRipple ||
            window?.outgoing == RecapScene.StatementRipple ||
            window?.incoming == RecapScene.StatementRipple
        val glRippleBitmap: Bitmap? = if (rippleVisible && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onProgress(0.28f, "Rendering shader...")
            withContext(Dispatchers.Default) {
                val localMs = (clampedTimeMs - RecapScene.StatementRipple.startMs).coerceAtLeast(0L)
                val phase = RecapMotion.ringPopPhase((localMs - RecapMotion.S5_RIPPLE_START_MS).coerceAtLeast(0L))
                renderRippleFrameBitmap(
                    width = PNG_WIDTH,
                    height = PNG_HEIGHT,
                    phase = phase,
                    tiltDegrees = RecapMotion.RIPPLE_TILT_DEGREES,
                    edgeColor = palette.tracks.rippleEdge,
                    coreColor = palette.tracks.rippleCore,
                    baseColor = palette.tracks.midBg
                )
            }
        } else {
            null
        }
        val glRippleImage = glRippleBitmap?.asImageBitmap()

        val timeState = mutableLongStateOf(clampedTimeMs)
        val renderer = withContext(Dispatchers.Main) {
            VideoFrameRenderer(
                host = offscreenHost,
                width = PNG_WIDTH,
                initialHeight = PNG_HEIGHT
            ) {
                MaterialExpressiveTheme(motionScheme = MotionScheme.expressive()) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(3f),
                        LocalRecapPreloadedArt provides preloaded,
                        LocalRecapWorkingUrls provides workingUrls,
                        LocalRecapExportRippleFrame provides glRippleImage
                    ) {
                        RecapStoryStage(
                            data = data,
                            palette = palette,
                            timeMs = { timeState.longValue },
                            isExporting = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        val bitmap = try {
            withContext(Dispatchers.Main) {
                currentCoroutineContext().ensureActive()
                onProgress(0.48f, "Rendering slide...")
                renderer.warmUp(2)
                renderer.advance(16.6)
                currentCoroutineContext().ensureActive()
                onProgress(0.76f, "Capturing 1080×1920 PNG...")
                val frame = renderer.capture()
                checkNotNull(frame.bitmap.copy(Bitmap.Config.ARGB_8888, false)) {
                    "Failed to copy rendered recap slide bitmap"
                }
            }
        } finally {
            withContext(Dispatchers.Main) { renderer.release() }
            glRippleBitmap?.recycle()
        }

        return withContext(Dispatchers.IO) {
            try {
                currentCoroutineContext().ensureActive()
                onProgress(0.92f, "Saving to gallery...")
                val fileName = "SpatialFlow_Recap_${data.year}_Slide${scene.index + 1}_${scene.id}_${System.currentTimeMillis()}.png"
                val uri = savePngToGalleryOrCache(context, bitmap, fileName)
                onProgress(1f, "Saved to gallery")
                uri
            } finally {
                bitmap.recycle()
            }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    suspend fun exportFinalCardPng(
        context: Context,
        offscreenHost: ViewGroup,
        data: ListeningRecapData,
        palette: RecapPalette,
        captureTimeMs: Long = RecapScene.FinalShareCard.startMs + 2_400L,
        workingUrls: Map<String, String> = emptyMap(),
        onProgress: (progress: Float, stage: String) -> Unit = { _, _ -> }
    ): Uri = exportSlidePng(
        context = context,
        offscreenHost = offscreenHost,
        data = data,
        palette = palette,
        scene = RecapScene.FinalShareCard,
        captureTimeMs = captureTimeMs,
        workingUrls = workingUrls,
        onProgress = onProgress
    )

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    suspend fun exportRecapMp4(
        context: Context,
        offscreenHost: ViewGroup,
        data: ListeningRecapData,
        palette: RecapPalette,
        onProgress: (Float) -> Unit = {}
    ): Uri {
        val timeState = mutableLongStateOf(0L)
        val totalFrames = ((RecapScene.TOTAL_DURATION_MS * MP4_FPS.toLong()) / 1000L).toInt()
        val frameDurationMs = 1000.0 / MP4_FPS.toDouble()
        // Pre-decode EVERY artwork synchronously before capturing frame 0 so zero grey tiles appear
        val preloaded = preloadAllArtworkBitmaps(context, data, sizePx = 960)

        val tempFile = withContext(Dispatchers.IO) {
            File(context.cacheDir, "recap_export_${System.currentTimeMillis()}.mp4")
        }

        val renderer = withContext(Dispatchers.Main) {
            VideoFrameRenderer(
                host = offscreenHost,
                width = MP4_WIDTH,
                initialHeight = MP4_HEIGHT
            ) {
                MaterialExpressiveTheme(motionScheme = MotionScheme.expressive()) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(3f),
                        LocalRecapPreloadedArt provides preloaded
                    ) {
                        RecapStoryStage(
                            data = data,
                            palette = palette,
                            timeMs = { timeState.longValue },
                            isExporting = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // Dedicated single-thread dispatcher keeps EGL context strictly bound to one thread
        val glExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "RecapEglEncoder") }
        val glDispatcher = glExecutor.asCoroutineDispatcher()

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var blitter: EglSurfaceBlitter? = null
        var inputSurface: Surface? = null
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        try {
            val format = MediaFormat.createVideoFormat(MIME_AVC, MP4_WIDTH, MP4_HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, MP4_BITRATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, MP4_FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec = MediaCodec.createEncoderByType(MIME_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            inputSurface = codec.createInputSurface()
            codec.start()
            muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val createdSurface = inputSurface
            withContext(glDispatcher) {
                blitter = EglSurfaceBlitter(createdSurface, MP4_WIDTH, MP4_HEIGHT)
            }
            withContext(Dispatchers.Main) { renderer.warmUp(2) }

            // Pre-check HARDWARE bitmap fallback (VideoFrameRenderer already supplies ARGB_8888 software frames)
            for (frameIdx in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val frameTimeMs = ((frameIdx.toLong() * 1000L) / MP4_FPS.toLong())
                    .coerceAtMost(RecapScene.TOTAL_DURATION_MS)
                val ptsNs = (frameIdx.toLong() * 1_000_000_000L) / MP4_FPS.toLong()

                val frame = withContext(Dispatchers.Main) {
                    timeState.longValue = frameTimeMs
                    renderer.advance(frameDurationMs)
                    renderer.capture()
                }

                // Upload bitmap on dedicated EGL thread & stamp EXACT presentationTimeNs
                val needsSwCopy = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    frame.bitmap.config == Bitmap.Config.HARDWARE
                val uploadBitmap = if (needsSwCopy) {
                    frame.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    frame.bitmap
                }
                val pair = withContext(glDispatcher) {
                    blitter?.drawFrame(uploadBitmap, ptsNs)
                    if (needsSwCopy) uploadBitmap.recycle()
                    drainEncoder(codec, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = false)
                }
                trackIndex = pair.first
                muxerStarted = pair.second

                if (frameIdx % 10 == 0 || frameIdx == totalFrames - 1) {
                    onProgress((frameIdx + 1).toFloat() / totalFrames.toFloat())
                }
            }

            currentCoroutineContext().ensureActive()
            codec.signalEndOfInputStream()
            withContext(glDispatcher) {
                drainEncoder(codec, muxer, bufferInfo, trackIndex, muxerStarted, endOfStream = true)
            }
        } catch (ce: CancellationException) {
            runCatching { tempFile.delete() }
            throw ce
        } finally {
            withContext(glDispatcher) { runCatching { blitter?.release() } }
            glDispatcher.close()
            glExecutor.shutdown()
            withContext(Dispatchers.Main) { renderer.release() }
            runCatching { inputSurface?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
        }

        return withContext(Dispatchers.IO) {
            publishVideoToGalleryOrCache(context, tempFile, "SpatialFlow_Recap_${data.year}_1080p60.mp4")
        }
    }

    /**
     * Minimal EGL14 + GLES20 texture blitter onto a `MediaCodec` input surface that
     * stamps exact nanosecond presentation timestamps (`EGLExt.eglPresentationTimeANDROID`)
     * so 1080p60 MP4 output always maintains exact duration & constant 60.000 fps.
     */
    private class EglSurfaceBlitter(surface: Surface, private val width: Int, private val height: Int) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
        private var program = 0
        private var texId = 0
        private var aPosLoc = -1
        private var aTexLoc = -1
        private var texAllocated = false

        private val vertexBuf: FloatBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        // Flip V because Android Bitmap row 0 is top, GL texture coord 0 is bottom
        private val texBuf: FloatBuffer = floatBuffer(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL14 display" }
            val version = IntArray(2)
            check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "EGL14 init failed" }

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            check(EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)) {
                "EGL14 chooseConfig failed"
            }
            val cfg = configs[0] ?: error("No recordable EGL14 config found")

            eglContext = EGL14.eglCreateContext(
                eglDisplay, cfg, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            eglSurface = EGL14.eglCreateWindowSurface(
                eglDisplay, cfg, surface, intArrayOf(EGL14.EGL_NONE), 0
            )
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                "EGL14 makeCurrent failed"
            }

            GLES20.glViewport(0, 0, width, height)
            program = buildProgram()
            aPosLoc = GLES20.glGetAttribLocation(program, "aPos")
            aTexLoc = GLES20.glGetAttribLocation(program, "aTex")
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            texId = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }

        fun drawFrame(bitmap: Bitmap, ptsNs: Long) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            // Allocate GPU texture storage once, then stream pixels in-place with texSubImage2D
            if (!texAllocated) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
                texAllocated = true
            } else {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
            }
            GLES20.glUseProgram(program)
            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuf)
            GLES20.glEnableVertexAttribArray(aTexLoc)
            GLES20.glVertexAttribPointer(aTexLoc, 2, GLES20.GL_FLOAT, false, 0, texBuf)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(aPosLoc)
            GLES20.glDisableVertexAttribArray(aTexLoc)

            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun release() {
            if (texId != 0) GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
            if (program != 0) GLES20.glDeleteProgram(program)
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }

        private fun buildProgram(): Int {
            val vSrc = """
                attribute vec2 aPos;
                attribute vec2 aTex;
                varying vec2 vTex;
                void main() {
                    gl_Position = vec4(aPos, 0.0, 1.0);
                    vTex = aTex;
                }
            """.trimIndent()
            val fSrc = """
                precision mediump float;
                varying vec2 vTex;
                uniform sampler2D uTex;
                void main() {
                    gl_FragColor = texture2D(uTex, vTex);
                }
            """.trimIndent()
            val vs = compile(GLES20.GL_VERTEX_SHADER, vSrc)
            val fs = compile(GLES20.GL_FRAGMENT_SHADER, fSrc)
            return GLES20.glCreateProgram().also {
                GLES20.glAttachShader(it, vs)
                GLES20.glAttachShader(it, fs)
                GLES20.glLinkProgram(it)
                GLES20.glDeleteShader(vs)
                GLES20.glDeleteShader(fs)
            }
        }

        private fun compile(type: Int, src: String): Int = GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, src)
            GLES20.glCompileShader(it)
        }

        private fun floatBuffer(data: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
    }

    /**
     * Pre-decodes every unique artwork URL (with automatic `fallbackUrl` retry)
     * into software `ImageBitmap`s so offscreen PNG/MP4 exports render 100% of covers synchronously.
     */
    private suspend fun preloadAllArtworkBitmaps(
        context: Context,
        data: ListeningRecapData,
        sizePx: Int,
        workingUrls: Map<String, String> = emptyMap()
    ): Map<String, ImageBitmap> = withContext(Dispatchers.IO) {
        val loader = context.imageLoader
        val out = ConcurrentHashMap<String, ImageBitmap>()
        val artworks = (data.galleryPool + data.topTracks.map { it.artwork } + data.topAlbums.map { it.artwork } + data.topArtists.map { it.artwork })
            .distinctBy { it.id }
        val semaphore = Semaphore(4)

        coroutineScope {
            artworks.map { art ->
                async {
                    semaphore.withPermit {
                        val base = com.codetrio.spatialflow.ui.library.recap.story.components.buildRecapArtworkCandidates(art)
                        val verified = workingUrls[art.id]
                            ?: art.url?.let { workingUrls[it] }
                            ?: art.fallbackUrl?.let { workingUrls[it] }
                        val candidates = if (!verified.isNullOrBlank()) {
                            listOf(verified) + base.filterNot { it == verified }
                        } else {
                            base
                        }
                        if (candidates.isEmpty()) return@withPermit

                        val existing = candidates.firstNotNullOfOrNull { out[it] }
                        if (existing != null) {
                            out.putIfAbsent(art.id, existing)
                            return@withPermit
                        }

                        var decoded: ImageBitmap? = null
                        for (url in candidates) {
                            decoded = runCatching {
                                val req = ImageRequest.Builder(context)
                                    .data(url)
                                    .diskCacheKey("recap_art_$url")
                                    .size(sizePx, sizePx)
                                    .allowHardware(false)
                                    .build()
                                loader.execute(req).drawable?.toBitmap()?.asImageBitmap()
                            }.getOrNull()
                            if (decoded != null) {
                                out[url] = decoded
                                break
                            }
                        }
                        if (decoded != null) {
                            candidates.forEach { out.putIfAbsent(it, decoded) }
                            out[art.id] = decoded
                        }
                    }
                }
            }.awaitAll()
        }
        out.toMap()
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        initialTrackIndex: Int,
        initialMuxerStarted: Boolean,
        endOfStream: Boolean
    ): Pair<Int, Boolean> {
        var trackIndex = initialTrackIndex
        var muxerStarted = initialMuxerStarted
        while (true) {
            val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) error("MediaCodec format changed twice")
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                outputIndex >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outputIndex)
                    if (encodedData != null && info.size > 0 && muxerStarted) {
                        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            encodedData.position(info.offset)
                            encodedData.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, encodedData, info)
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
        return trackIndex to muxerStarted
    }

    private fun savePngToGalleryOrCache(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SpatialFlow")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create MediaStore entry")
            try {
                val out = resolver.openOutputStream(uri) ?: error("Could not open MediaStore stream")
                out.use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG compression failed" } }
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, publish, null, null)
                return uri
            } catch (err: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw err
            }
        }
        val canWritePublic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (canWritePublic) {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "SpatialFlow")
            if (dir.exists() || dir.mkdirs()) {
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG compression failed" }
                }
                MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf("image/png"), null)
                return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }
        }
        val outFile = File(context.cacheDir, fileName)
        FileOutputStream(outFile).use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG compression failed" }
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    }

    private fun publishVideoToGalleryOrCache(context: Context, tempFile: File, fileName: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/SpatialFlow")
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().use { input -> input.copyTo(out) }
                }
                tempFile.delete()
                return uri
            }
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile)
    }
}
