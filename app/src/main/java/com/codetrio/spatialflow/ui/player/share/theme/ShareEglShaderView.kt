package com.codetrio.spatialflow.ui.player.share.theme

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "ShareEglShaderView"

/**
 * Immutable uniform bundle for [SeasonalShadersGlsl.SHARE_FLUID_FRAGMENT_SHADER].
 * All fields are flat primitives / [Color] (zero collections, zero per-frame allocations).
 */
internal data class ShareFluidUniforms(
    val bg: Color,
    val color1: Color,
    val color2: Color,
    val color3: Color,
    val overlayTop: Color,
    val overlayMid: Color,
    val overlayBot: Color,
    val coverMix: Float = 1.0f,
    val coverDim: Float = 1.0f,
    val scrimTopAlpha: Float = 0.08f,
    val scrimBotAlpha: Float = 0.34f,
    val snowBackStrength: Float = 0f,
    val seed: Float = 0f,
)

/**
 * Transparent overlay preview host for [SeasonalShadersGlsl.SHARE_FOREGROUND_OVERLAY_SHADER]
 * (top-edge twinkling string lights + sparse faint front snow, premultiplied alpha).
 */
@Composable
internal fun ShareForegroundEglView(
    lightsEnabled: Boolean,
    snowStrength: Float,
    seed: Float,
    timeSecondsProvider: () -> Float,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
) {
    val latestLights = rememberUpdatedState(lightsEnabled)
    val latestSnow = rememberUpdatedState(snowStrength)
    val latestSeed = rememberUpdatedState(seed)
    val latestTime = rememberUpdatedState(timeSecondsProvider)
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember {
        ShareForegroundEglRenderer(
            lightsProvider = { latestLights.value },
            snowProvider = { latestSnow.value },
            seedProvider = { latestSeed.value },
            timeSecondsProvider = { latestTime.value() },
        )
    }

    LaunchedEffect(lightsEnabled, snowStrength, seed) {
        renderer.markDirty()
    }

    DisposableEffect(lifecycleOwner, isActive, renderer) {
        fun syncRunning(resumed: Boolean) {
            renderer.setRunning(isActive && resumed)
        }
        val observer = LifecycleEventObserver { _, _ ->
            syncRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        syncRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderer.setRunning(false)
        }
    }

    DisposableEffect(renderer) {
        onDispose { renderer.shutdown() }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = renderer
            }
        },
        modifier = modifier,
    )
}

/**
 * Preview host for [SeasonalShadersGlsl.SHARE_FLUID_FRAGMENT_SHADER] backed by a [TextureView]
 * and lightweight OpenGL ES 2.0 quad renderer so preview and Media3 export run the exact same
 * GLSL shader code on `minSdk 25+`.
 *
 * - Compiles shaders & caches uniform locations once per EGL surface.
 * - Updates only uniforms per frame (zero allocations in draw loop).
 * - Reads [timeSecondsProvider] inside the GL frame callback (zero Compose recomposition).
 * - Pauses when invisible / lifecycle paused; releases GL/EGL resources cleanly on dispose.
 */
@Composable
internal fun ShareFluidEglView(
    uniforms: ShareFluidUniforms,
    coverBitmap: Bitmap?,
    timeSecondsProvider: () -> Float,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    useLowResEffects: Boolean = false,
) {
    val latestUniforms = rememberUpdatedState(uniforms)
    val latestTimeProvider = rememberUpdatedState(timeSecondsProvider)
    val latestCover = rememberUpdatedState(coverBitmap)
    val latestLowRes = rememberUpdatedState(useLowResEffects)

    val lifecycleOwner = LocalLifecycleOwner.current
    val renderer = remember {
        ShareFluidEglRenderer(
            uniformsProvider = { latestUniforms.value },
            coverProvider = { latestCover.value },
            timeSecondsProvider = { latestTimeProvider.value() },
            lowResProvider = { latestLowRes.value },
        )
    }

    LaunchedEffect(uniforms, coverBitmap) {
        renderer.markDirty()
    }

    DisposableEffect(lifecycleOwner, isActive, renderer) {
        fun updateRunning(lifecycleResumed: Boolean) {
            renderer.setRunning(isActive && lifecycleResumed)
        }
        val observer = LifecycleEventObserver { _, _ ->
            updateRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        updateRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderer.setRunning(false)
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            renderer.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                surfaceTextureListener = renderer
            }
        },
        modifier = modifier,
    )
}

private class ShareFluidEglRenderer(
    private val uniformsProvider: () -> ShareFluidUniforms,
    private val coverProvider: () -> Bitmap?,
    private val timeSecondsProvider: () -> Float,
    private val lowResProvider: () -> Boolean,
) : TextureView.SurfaceTextureListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var coverTexId = 0
    private var uploadedCover: Bitmap? = null
    private var hasCover = false

    private var surfaceWidth = 1
    private var surfaceHeight = 1
    private var renderWidth = 0
    private var renderHeight = 0
    private var lastFrameNanos = 0L

    // Cached uniform / attribute locations (looked up once on init)
    private var locPos = -1
    private var locRes = -1
    private var locTime = -1
    private var locCoverTex = -1
    private var locHasCover = -1
    private var locCoverMix = -1
    private var locCoverDim = -1
    private var locFlipCoverY = -1
    private var locBg = -1
    private var locC1 = -1
    private var locC2 = -1
    private var locC3 = -1
    private var locOvTop = -1
    private var locOvMid = -1
    private var locOvBot = -1
    private var locScrimTop = -1
    private var locScrimBot = -1
    private var locSnowBack = -1
    private var locSeed = -1

    private val running = AtomicBoolean(false)
    private val dirty = AtomicBoolean(true)
    private var surfaceReady = false
    private var frameScheduled = false
    private var destroyed = false

    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        frameScheduled = false
        if (!surfaceReady || destroyed) return@FrameCallback
        val isRun = running.get()
        // Cap Fluid preview to ~60fps on 120Hz displays when low-RAM/throttled
        val skipForThrottle = isRun && lowResProvider() &&
            lastFrameNanos != 0L && (frameTimeNanos - lastFrameNanos) < 15_000_000L
        if (!skipForThrottle && (isRun || dirty.compareAndSet(true, false))) {
            lastFrameNanos = frameTimeNanos
            drawSingleFrame()
        }
        if (isRun) {
            scheduleNextFrame()
        }
    }

    private fun ensureThread(): Handler {
        glHandler?.let { return it }
        val thread = HandlerThread("ShareFluidEgl").apply { start() }
        return Handler(thread.looper).also {
            glThread = thread
            glHandler = it
        }
    }

    fun setRunning(shouldRun: Boolean) {
        running.set(shouldRun)
        val h = glHandler ?: return
        h.post {
            if (destroyed || !surfaceReady) return@post
            if (shouldRun) {
                scheduleNextFrame()
            } else {
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                if (dirty.compareAndSet(true, false)) {
                    drawSingleFrame()
                }
            }
        }
    }

    fun markDirty() {
        dirty.set(true)
        val h = glHandler ?: return
        h.post {
            if (destroyed || !surfaceReady) return@post
            if (!frameScheduled) {
                scheduleNextFrame()
            }
        }
    }

    fun shutdown() {
        running.set(false)
        val h = glHandler
        val t = glThread
        if (h != null) {
            h.post {
                destroyed = true
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                releaseGl()
                t?.quitSafely()
            }
        } else {
            destroyed = true
        }
        glHandler = null
        glThread = null
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        destroyed = false
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        ensureThread().post {
            if (destroyed) return@post
            applyBufferScale(surface)
            if (!initEgl(surface)) return@post
            if (!initProgram()) {
                releaseGl()
                return@post
            }
            surfaceReady = true
            dirty.set(true)
            drawSingleFrame()
            if (running.get()) {
                scheduleNextFrame()
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        glHandler?.post {
            if (destroyed || !surfaceReady) return@post
            applyBufferScale(surface)
            drawSingleFrame()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        running.set(false)
        val h = glHandler
        if (h != null) {
            h.post {
                surfaceReady = false
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                releaseGl()
            }
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun applyBufferScale(surface: SurfaceTexture) {
        val scale = if (lowResProvider()) 0.5f else 1.0f
        val targetW = (surfaceWidth * scale).toInt().coerceAtLeast(1)
        val targetH = (surfaceHeight * scale).toInt().coerceAtLeast(1)
        if (targetW != renderWidth || targetH != renderHeight) {
            renderWidth = targetW
            renderHeight = targetH
            surface.setDefaultBufferSize(renderWidth, renderHeight)
        }
    }

    private fun scheduleNextFrame() {
        if (frameScheduled || destroyed || !surfaceReady) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun initEgl(surface: SurfaceTexture): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            Log.e(TAG, "eglGetDisplay failed")
            return false
        }
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            Log.e(TAG, "eglInitialize failed")
            return false
        }
        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            Log.e(TAG, "eglChooseConfig failed")
            return false
        }
        val config = configs[0] ?: return false
        val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            Log.e(TAG, "eglCreateContext failed")
            return false
        }
        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, surfaceAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "eglCreateWindowSurface failed")
            return false
        }
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            Log.e(TAG, "eglMakeCurrent failed")
            return false
        }
        return true
    }

    private fun initProgram(): Boolean {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER) ?: return false
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, SeasonalShadersGlsl.SHARE_FLUID_FRAGMENT_SHADER) ?: run {
            GLES20.glDeleteShader(vs)
            return false
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "GL link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return false
        }
        program = prog
        locPos = GLES20.glGetAttribLocation(prog, "aFramePosition")
        locRes = GLES20.glGetUniformLocation(prog, "u_resolution")
        locTime = GLES20.glGetUniformLocation(prog, "u_time")
        locCoverTex = GLES20.glGetUniformLocation(prog, "u_coverTex")
        locHasCover = GLES20.glGetUniformLocation(prog, "u_hasCover")
        locCoverMix = GLES20.glGetUniformLocation(prog, "u_coverMix")
        locCoverDim = GLES20.glGetUniformLocation(prog, "u_coverDim")
        locFlipCoverY = GLES20.glGetUniformLocation(prog, "u_flipCoverY")
        locBg = GLES20.glGetUniformLocation(prog, "u_colorBg")
        locC1 = GLES20.glGetUniformLocation(prog, "u_color1")
        locC2 = GLES20.glGetUniformLocation(prog, "u_color2")
        locC3 = GLES20.glGetUniformLocation(prog, "u_color3")
        locOvTop = GLES20.glGetUniformLocation(prog, "u_overlayTop")
        locOvMid = GLES20.glGetUniformLocation(prog, "u_overlayMid")
        locOvBot = GLES20.glGetUniformLocation(prog, "u_overlayBot")
        locScrimTop = GLES20.glGetUniformLocation(prog, "u_scrimTopAlpha")
        locScrimBot = GLES20.glGetUniformLocation(prog, "u_scrimBotAlpha")
        locSnowBack = GLES20.glGetUniformLocation(prog, "u_snowBackStrength")
        locSeed = GLES20.glGetUniformLocation(prog, "u_seed")

        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        coverTexId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, coverTexId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val fallback = SeasonalShadersGlsl.createFallbackCoverBitmap()
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, fallback, 0)
        fallback.recycle()
        uploadedCover = null
        hasCover = false
        return true
    }

    private fun drawSingleFrame() {
        if (!surfaceReady || program == 0 || eglSurface == EGL14.EGL_NO_SURFACE) return
        val nextCover = coverProvider()
        if (nextCover !== uploadedCover) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, coverTexId)
            if (nextCover != null && !nextCover.isRecycled) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, nextCover, 0)
                hasCover = true
            } else {
                hasCover = false
            }
            uploadedCover = nextCover
        }

        val u = uniformsProvider()
        val timeSec = timeSecondsProvider()

        GLES20.glViewport(0, 0, renderWidth, renderHeight)
        GLES20.glUseProgram(program)
        GLES20.glUniform2f(locRes, renderWidth.toFloat(), renderHeight.toFloat())
        GLES20.glUniform1f(locTime, timeSec)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, coverTexId)
        GLES20.glUniform1i(locCoverTex, 0)
        GLES20.glUniform1f(locHasCover, if (hasCover) 1f else 0f)
        GLES20.glUniform1f(locCoverMix, u.coverMix)
        GLES20.glUniform1f(locCoverDim, u.coverDim)
        GLES20.glUniform1f(locFlipCoverY, 0f)
        GLES20.glUniform4f(locBg, u.bg.red, u.bg.green, u.bg.blue, u.bg.alpha)
        GLES20.glUniform4f(locC1, u.color1.red, u.color1.green, u.color1.blue, u.color1.alpha)
        GLES20.glUniform4f(locC2, u.color2.red, u.color2.green, u.color2.blue, u.color2.alpha)
        GLES20.glUniform4f(locC3, u.color3.red, u.color3.green, u.color3.blue, u.color3.alpha)
        GLES20.glUniform4f(locOvTop, u.overlayTop.red, u.overlayTop.green, u.overlayTop.blue, u.overlayTop.alpha)
        GLES20.glUniform4f(locOvMid, u.overlayMid.red, u.overlayMid.green, u.overlayMid.blue, u.overlayMid.alpha)
        GLES20.glUniform4f(locOvBot, u.overlayBot.red, u.overlayBot.green, u.overlayBot.blue, u.overlayBot.alpha)
        GLES20.glUniform1f(locScrimTop, u.scrimTopAlpha)
        GLES20.glUniform1f(locScrimBot, u.scrimBotAlpha)
        GLES20.glUniform1f(locSnowBack, u.snowBackStrength)
        GLES20.glUniform1f(locSeed, u.seed)

        quadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(locPos)
        GLES20.glVertexAttribPointer(locPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun compileShader(type: Int, src: String): Int? {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return null
        }
        return shader
    }

    private fun releaseGl() {
        if (coverTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(coverTexId), 0)
            coverTexId = 0
        }
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        uploadedCover = null
        hasCover = false
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}

private class ShareForegroundEglRenderer(
    private val lightsProvider: () -> Boolean,
    private val snowProvider: () -> Float,
    private val seedProvider: () -> Float,
    private val timeSecondsProvider: () -> Float,
) : TextureView.SurfaceTextureListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0

    private var width = 1
    private var height = 1
    private var locPos = -1
    private var locRes = -1
    private var locTime = -1
    private var locLights = -1
    private var locSnow = -1
    private var locSeed = -1

    private val running = AtomicBoolean(false)
    private val dirty = AtomicBoolean(true)
    private var surfaceReady = false
    private var frameScheduled = false
    private var destroyed = false

    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val frameCallback = Choreographer.FrameCallback {
        frameScheduled = false
        if (!surfaceReady || destroyed) return@FrameCallback
        if (running.get() || dirty.compareAndSet(true, false)) {
            drawSingleFrame()
        }
        if (running.get()) scheduleNextFrame()
    }

    private fun ensureThread(): Handler {
        glHandler?.let { return it }
        val thread = HandlerThread("ShareFgEgl").apply { start() }
        return Handler(thread.looper).also {
            glThread = thread
            glHandler = it
        }
    }

    fun setRunning(shouldRun: Boolean) {
        running.set(shouldRun)
        val h = glHandler ?: return
        h.post {
            if (destroyed || !surfaceReady) return@post
            if (shouldRun) {
                scheduleNextFrame()
            } else {
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                if (dirty.compareAndSet(true, false)) drawSingleFrame()
            }
        }
    }

    fun markDirty() {
        dirty.set(true)
        val h = glHandler ?: return
        h.post {
            if (destroyed || !surfaceReady) return@post
            if (!frameScheduled) scheduleNextFrame()
        }
    }

    fun shutdown() {
        running.set(false)
        val h = glHandler
        val t = glThread
        if (h != null) {
            h.post {
                destroyed = true
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                releaseGl()
                t?.quitSafely()
            }
        } else {
            destroyed = true
        }
        glHandler = null
        glThread = null
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, w: Int, h: Int) {
        destroyed = false
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        ensureThread().post {
            if (destroyed) return@post
            surface.setDefaultBufferSize(width, height)
            if (!initEgl(surface) || !initProgram()) {
                releaseGl()
                return@post
            }
            surfaceReady = true
            dirty.set(true)
            drawSingleFrame()
            if (running.get()) scheduleNextFrame()
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        glHandler?.post {
            if (destroyed || !surfaceReady) return@post
            surface.setDefaultBufferSize(width, height)
            drawSingleFrame()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        running.set(false)
        glHandler?.post {
            surfaceReady = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            frameScheduled = false
            releaseGl()
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun scheduleNextFrame() {
        if (frameScheduled || destroyed || !surfaceReady) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun initEgl(surface: SurfaceTexture): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false
        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            return false
        }
        val config = configs[0] ?: return false
        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    private fun initProgram(): Boolean {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER) ?: return false
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, SeasonalShadersGlsl.SHARE_FOREGROUND_OVERLAY_SHADER) ?: run {
            GLES20.glDeleteShader(vs)
            return false
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Foreground GL link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return false
        }
        program = prog
        locPos = GLES20.glGetAttribLocation(prog, "aFramePosition")
        locRes = GLES20.glGetUniformLocation(prog, "u_resolution")
        locTime = GLES20.glGetUniformLocation(prog, "u_time")
        locLights = GLES20.glGetUniformLocation(prog, "u_lightsEnabled")
        locSnow = GLES20.glGetUniformLocation(prog, "u_snowStrength")
        locSeed = GLES20.glGetUniformLocation(prog, "u_seed")
        return true
    }

    private fun drawSingleFrame() {
        if (!surfaceReady || program == 0 || eglSurface == EGL14.EGL_NO_SURFACE) return
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glUniform2f(locRes, width.toFloat(), height.toFloat())
        GLES20.glUniform1f(locTime, timeSecondsProvider())
        GLES20.glUniform1f(locLights, if (lightsProvider()) 1f else 0f)
        GLES20.glUniform1f(locSnow, snowProvider())
        GLES20.glUniform1f(locSeed, seedProvider())
        quadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(locPos)
        GLES20.glVertexAttribPointer(locPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun compileShader(type: Int, src: String): Int? {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Foreground shader compile error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return null
        }
        return shader
    }

    private fun releaseGl() {
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}

/**
 * Single-TextureView preview host for YouTube video backgrounds using `GL_TEXTURE_EXTERNAL_OES`
 * (`samplerExternalOES`) inside the shared GLSL ES 2.0 video shader body.
 *
 * ExoPlayer renders video directly onto the [Surface] emitted by [onVideoSurfaceChanged] — zero
 * hidden stacked `VideoSurface`, zero downscaling of video frames, calm readability dim + light
 * warm seasonal tint + 2 procedural back snow layers in one pass.
 */
@Composable
internal fun ShareVideoOesEglView(
    videoAspect: Float,
    dimFactor: Float,
    tintColor: Color,
    tintStrength: Float,
    snowBackStrength: Float,
    seed: Float,
    timeSecondsProvider: () -> Float,
    onVideoSurfaceChanged: (Surface?) -> Unit,
    modifier: Modifier = Modifier,
    blurStrength: Float = 0f,
    isActive: Boolean = true,
) {
    val latestAspect = rememberUpdatedState(videoAspect)
    val latestDim = rememberUpdatedState(dimFactor)
    val latestBlur = rememberUpdatedState(blurStrength)
    val latestTint = rememberUpdatedState(tintColor)
    val latestTintStrength = rememberUpdatedState(tintStrength)
    val latestSnow = rememberUpdatedState(snowBackStrength)
    val latestSeed = rememberUpdatedState(seed)
    val latestTime = rememberUpdatedState(timeSecondsProvider)
    val latestSurfaceCb = rememberUpdatedState(onVideoSurfaceChanged)
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember {
        ShareVideoOesEglRenderer(
            aspectProvider = { latestAspect.value },
            dimProvider = { latestDim.value },
            blurProvider = { latestBlur.value },
            tintProvider = { latestTint.value },
            tintStrengthProvider = { latestTintStrength.value },
            snowProvider = { latestSnow.value },
            seedProvider = { latestSeed.value },
            timeSecondsProvider = { latestTime.value() },
            surfaceCallback = { latestSurfaceCb.value(it) },
        )
    }

    LaunchedEffect(videoAspect, dimFactor, blurStrength, tintColor, tintStrength, snowBackStrength, seed) {
        renderer.markDirty()
    }

    DisposableEffect(lifecycleOwner, isActive, renderer) {
        fun syncRunning(resumed: Boolean) {
            renderer.setRunning(isActive && resumed)
        }
        val observer = LifecycleEventObserver { _, _ ->
            syncRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        syncRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderer.setRunning(false)
        }
    }

    DisposableEffect(renderer) {
        onDispose { renderer.shutdown() }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                surfaceTextureListener = renderer
            }
        },
        modifier = modifier,
    )
}

private class ShareVideoOesEglRenderer(
    private val aspectProvider: () -> Float,
    private val dimProvider: () -> Float,
    private val blurProvider: () -> Float,
    private val tintProvider: () -> Color,
    private val tintStrengthProvider: () -> Float,
    private val snowProvider: () -> Float,
    private val seedProvider: () -> Float,
    private val timeSecondsProvider: () -> Float,
    private val surfaceCallback: (Surface?) -> Unit,
) : TextureView.SurfaceTextureListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private val mainHandler = Handler(android.os.Looper.getMainLooper())

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var oesBlitProgram = 0
    private var kawaseDownProgram = 0
    private var kawaseUpProgram = 0
    private var final2dProgram = 0
    private var oesTexId = 0
    private var l1Fbo = 0; private var l1Tex = 0
    private var l2Fbo = 0; private var l2Tex = 0
    private var l3Fbo = 0; private var l3Tex = 0
    private var l4Fbo = 0; private var l4Tex = 0
    private var l1W = 0; private var l1H = 0
    private var l2W = 0; private var l2H = 0
    private var l3W = 0; private var l3H = 0
    private var l4W = 0; private var l4H = 0
    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private val texMatrix = FloatArray(16)
    private val halfPixelScratch = FloatArray(2)
    @Volatile private var hasNewVideoFrame = false

    private var width = 1
    private var height = 1

    private var locPos = -1
    private var locVideoTex = -1
    private var locTexMatrix = -1
    private var locRes = -1
    private var locTime = -1
    private var locCropScale = -1
    private var locDim = -1
    private var locTint = -1
    private var locTintStrength = -1
    private var locSnowBack = -1
    private var locSeed = -1

    // Locations for lazy Dual-Kawase pyramid (OES -> L1 -> L2 -> L3 -> L2 -> L1 -> screen)
    private var bPos = -1
    private var bVideoTex = -1
    private var bTexMatrix = -1
    private var bCropScale = -1
    private var kdPos = -1
    private var kdTex = -1
    private var kdHalfPixel = -1
    private var kdOffset = -1
    private var kuPos = -1
    private var kuTex = -1
    private var kuHalfPixel = -1
    private var kuOffset = -1
    private var fPos = -1
    private var fTex = -1
    private var fRes = -1
    private var fTime = -1
    private var fCropScale = -1
    private var fDim = -1
    private var fTint = -1
    private var fTintStrength = -1
    private var fSnowBack = -1
    private var fSeed = -1

    private val running = AtomicBoolean(false)
    private val dirty = AtomicBoolean(true)
    private var surfaceReady = false
    private var frameScheduled = false
    private var destroyed = false

    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val frameCallback = Choreographer.FrameCallback {
        frameScheduled = false
        if (!surfaceReady || destroyed) return@FrameCallback
        val needsSnowTick = running.get() && snowProvider() > 0.01f
        if (needsSnowTick || dirty.compareAndSet(true, false) || hasNewVideoFrame) {
            drawSingleFrame()
        }
        if (running.get()) scheduleNextFrame()
    }

    private fun ensureThread(): Handler {
        glHandler?.let { return it }
        val thread = HandlerThread("ShareVideoOesEgl").apply { start() }
        return Handler(thread.looper).also {
            glThread = thread
            glHandler = it
        }
    }

    fun setRunning(shouldRun: Boolean) {
        running.set(shouldRun)
        val h = glHandler ?: return
        h.post {
            if (destroyed || !surfaceReady) return@post
            if (shouldRun) {
                scheduleNextFrame()
            } else {
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                if (dirty.compareAndSet(true, false)) drawSingleFrame()
            }
        }
    }

    fun markDirty() {
        dirty.set(true)
        val h = glHandler ?: return
        h.post {
            if (destroyed || !surfaceReady) return@post
            if (!frameScheduled) scheduleNextFrame()
        }
    }

    fun shutdown() {
        running.set(false)
        val h = glHandler
        val t = glThread
        // Clear player video surface synchronously on main thread BEFORE abandoning SurfaceTexture
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            surfaceCallback(null)
        } else {
            val detached = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                try {
                    surfaceCallback(null)
                } finally {
                    detached.countDown()
                }
            }
            runCatching { detached.await(150, java.util.concurrent.TimeUnit.MILLISECONDS) }
        }
        if (h != null) {
            h.post {
                destroyed = true
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                frameScheduled = false
                releaseGl()
                t?.quitSafely()
            }
        } else {
            destroyed = true
        }
        glHandler = null
        glThread = null
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, w: Int, h: Int) {
        destroyed = false
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        ensureThread().post {
            if (destroyed) return@post
            // Video stays at 100% full output resolution
            surface.setDefaultBufferSize(width, height)
            if (!initEgl(surface) || !initProgram()) {
                releaseGl()
                return@post
            }
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            oesTexId = ids[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            val st = SurfaceTexture(oesTexId).apply {
                setOnFrameAvailableListener {
                    hasNewVideoFrame = true
                    markDirty()
                }
            }
            val outSurface = Surface(st)
            videoSurfaceTexture = st
            videoSurface = outSurface
            surfaceReady = true
            android.opengl.Matrix.setIdentityM(texMatrix, 0)
            mainHandler.post { if (!destroyed) surfaceCallback(outSurface) }
            if (running.get()) scheduleNextFrame()
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        glHandler?.post {
            if (destroyed || !surfaceReady) return@post
            surface.setDefaultBufferSize(width, height)
            drawSingleFrame()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        running.set(false)
        // onSurfaceTextureDestroyed runs on main thread — detach ExoPlayer synchronously BEFORE releasing GL surface
        surfaceCallback(null)
        glHandler?.post {
            surfaceReady = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            frameScheduled = false
            releaseGl()
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun scheduleNextFrame() {
        if (frameScheduled || destroyed || !surfaceReady) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun initEgl(surface: SurfaceTexture): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false
        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            return false
        }
        val config = configs[0] ?: return false
        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    private fun initProgram(): Boolean {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER) ?: return false
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, SeasonalShadersGlsl.SHARE_VIDEO_OES_FRAGMENT_SHADER) ?: run {
            GLES20.glDeleteShader(vs)
            return false
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Video OES GL link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return false
        }
        program = prog
        locPos = GLES20.glGetAttribLocation(prog, "aFramePosition")
        locVideoTex = GLES20.glGetUniformLocation(prog, "u_videoTex")
        locTexMatrix = GLES20.glGetUniformLocation(prog, "u_texMatrix")
        locRes = GLES20.glGetUniformLocation(prog, "u_resolution")
        locTime = GLES20.glGetUniformLocation(prog, "u_time")
        locCropScale = GLES20.glGetUniformLocation(prog, "u_cropScale")
        locDim = GLES20.glGetUniformLocation(prog, "u_dimFactor")
        locTint = GLES20.glGetUniformLocation(prog, "u_tintColor")
        locTintStrength = GLES20.glGetUniformLocation(prog, "u_tintStrength")
        locSnowBack = GLES20.glGetUniformLocation(prog, "u_snowBackStrength")
        locSeed = GLES20.glGetUniformLocation(prog, "u_seed")
        return true
    }

    private fun drawSingleFrame() {
        if (!surfaceReady || program == 0 || eglSurface == EGL14.EGL_NO_SURFACE) return
        val st = videoSurfaceTexture
        if (st != null && hasNewVideoFrame) {
            hasNewVideoFrame = false
            runCatching {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
            }
        }

        val viewAspect = width.toFloat() / height.toFloat().coerceAtLeast(1f)
        val vAspect = aspectProvider().coerceAtLeast(0.1f)
        val cropSx: Float
        val cropSy: Float
        if (abs(viewAspect - vAspect) < 0.002f) {
            cropSx = 1f; cropSy = 1f
        } else if (vAspect > viewAspect) {
            cropSx = vAspect / viewAspect; cropSy = 1f
        } else {
            cropSx = 1f; cropSy = viewAspect / vAspect
        }

        val blurStrength = blurProvider().coerceIn(0f, 1f)
        val tint = tintProvider()
        val dim = dimProvider()
        val tintStrength = tintStrengthProvider()
        val snowBack = snowProvider()
        val seed = seedProvider()
        val timeSec = timeSecondsProvider()

        val params = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(blurStrength)
        if (params.enabled && ensureBlurPipeline()) {
            GLES20.glDisable(GLES20.GL_BLEND)

            // 1. Center-crop OES video into 1/2-res FBO L1 (anti-aliased progressive start)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, l1Fbo)
            GLES20.glViewport(0, 0, l1W, l1H)
            GLES20.glUseProgram(oesBlitProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
            GLES20.glUniform1i(bVideoTex, 0)
            GLES20.glUniformMatrix4fv(bTexMatrix, 1, false, texMatrix, 0)
            GLES20.glUniform2f(bCropScale, cropSx, cropSy)
            quadBuffer.position(0)
            GLES20.glEnableVertexAttribArray(bPos)
            GLES20.glVertexAttribPointer(bPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            // 2. 4-level Dual-Kawase pyramid (matches export DualKawaseBlurEffect identically)
            runKawasePass(down = true, srcTex = l1Tex, dstFbo = l2Fbo, dstW = l2W, dstH = l2H, offset = params.offset1)
            if (params.useLevel3) {
                runKawasePass(down = true, srcTex = l2Tex, dstFbo = l3Fbo, dstW = l3W, dstH = l3H, offset = params.offset2)
                if (params.useLevel4) {
                    runKawasePass(down = true, srcTex = l3Tex, dstFbo = l4Fbo, dstW = l4W, dstH = l4H, offset = params.offset3)
                    if (params.extraBounce1Offset > 0f) {
                        runKawasePass(down = false, srcTex = l4Tex, dstFbo = l3Fbo, dstW = l3W, dstH = l3H, offset = params.extraBounce1Offset)
                        runKawasePass(down = true, srcTex = l3Tex, dstFbo = l4Fbo, dstW = l4W, dstH = l4H, offset = params.extraBounce1Offset)
                    }
                    if (params.extraBounce2Offset > 0f) {
                        runKawasePass(down = false, srcTex = l4Tex, dstFbo = l3Fbo, dstW = l3W, dstH = l3H, offset = params.extraBounce2Offset)
                        runKawasePass(down = true, srcTex = l3Tex, dstFbo = l4Fbo, dstW = l4W, dstH = l4H, offset = params.extraBounce2Offset)
                    }
                    if (params.extraBounce3Offset > 0f) {
                        runKawasePass(down = false, srcTex = l4Tex, dstFbo = l3Fbo, dstW = l3W, dstH = l3H, offset = params.extraBounce3Offset)
                        runKawasePass(down = true, srcTex = l3Tex, dstFbo = l4Fbo, dstW = l4W, dstH = l4H, offset = params.extraBounce3Offset)
                    }
                    runKawasePass(down = false, srcTex = l4Tex, dstFbo = l3Fbo, dstW = l3W, dstH = l3H, offset = params.offset3)
                }
                runKawasePass(down = false, srcTex = l3Tex, dstFbo = l2Fbo, dstW = l2W, dstH = l2H, offset = params.offset2)
            }
            runKawasePass(down = false, srcTex = l2Tex, dstFbo = l1Fbo, dstW = l1W, dstH = l1H, offset = params.offset1)

            // 3. Composite smoothly blurred L1 texture onto screen with shared dim/tint/snow/dither
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glUseProgram(final2dProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, l1Tex)
            GLES20.glUniform1i(fTex, 0)
            GLES20.glUniform2f(fRes, width.toFloat(), height.toFloat())
            GLES20.glUniform1f(fTime, timeSec)
            GLES20.glUniform2f(fCropScale, 1f, 1f)
            GLES20.glUniform1f(fDim, dim)
            GLES20.glUniform4f(fTint, tint.red, tint.green, tint.blue, tint.alpha)
            GLES20.glUniform1f(fTintStrength, tintStrength)
            GLES20.glUniform1f(fSnowBack, snowBack)
            GLES20.glUniform1f(fSeed, seed)
            quadBuffer.position(0)
            GLES20.glEnableVertexAttribArray(fPos)
            GLES20.glVertexAttribPointer(fPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } else {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
            GLES20.glUniform1i(locVideoTex, 0)
            GLES20.glUniformMatrix4fv(locTexMatrix, 1, false, texMatrix, 0)
            GLES20.glUniform2f(locRes, width.toFloat(), height.toFloat())
            GLES20.glUniform1f(locTime, timeSec)
            GLES20.glUniform2f(locCropScale, cropSx, cropSy)
            GLES20.glUniform1f(locDim, dim)
            GLES20.glUniform4f(locTint, tint.red, tint.green, tint.blue, tint.alpha)
            GLES20.glUniform1f(locTintStrength, tintStrength)
            GLES20.glUniform1f(locSnowBack, snowBack)
            GLES20.glUniform1f(locSeed, seed)

            quadBuffer.position(0)
            GLES20.glEnableVertexAttribArray(locPos)
            GLES20.glVertexAttribPointer(locPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun linkProgram(fragmentSrc: String): Int? {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, SeasonalShadersGlsl.SHARE_QUAD_VERTEX_SHADER) ?: return null
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc) ?: run {
            GLES20.glDeleteShader(vs)
            return null
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Video blur GL link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return null
        }
        return prog
    }

    private fun runKawasePass(down: Boolean, srcTex: Int, dstFbo: Int, dstW: Int, dstH: Int, offset: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, dstFbo)
        GLES20.glViewport(0, 0, dstW, dstH)
        val prog = if (down) kawaseDownProgram else kawaseUpProgram
        val pPos = if (down) kdPos else kuPos
        val pTex = if (down) kdTex else kuTex
        val pHp = if (down) kdHalfPixel else kuHalfPixel
        val pOff = if (down) kdOffset else kuOffset
        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, srcTex)
        GLES20.glUniform1i(pTex, 0)
        halfPixelScratch[0] = 0.5f / dstW.toFloat()
        halfPixelScratch[1] = 0.5f / dstH.toFloat()
        GLES20.glUniform2f(pHp, halfPixelScratch[0], halfPixelScratch[1])
        GLES20.glUniform1f(pOff, offset)
        quadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(pPos)
        GLES20.glVertexAttribPointer(pPos, 2, GLES20.GL_FLOAT, false, 0, quadBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun ensureBlurPipeline(): Boolean {
        if (oesBlitProgram == 0) {
            oesBlitProgram = linkProgram(SeasonalShadersGlsl.SHARE_VIDEO_OES_BLIT_SHADER) ?: return false
            bPos = GLES20.glGetAttribLocation(oesBlitProgram, "aFramePosition")
            bVideoTex = GLES20.glGetUniformLocation(oesBlitProgram, "u_videoTex")
            bTexMatrix = GLES20.glGetUniformLocation(oesBlitProgram, "u_texMatrix")
            bCropScale = GLES20.glGetUniformLocation(oesBlitProgram, "u_cropScale")
        }
        if (kawaseDownProgram == 0) {
            kawaseDownProgram = linkProgram(SeasonalShadersGlsl.SHARE_KAWASE_DOWN_SHADER) ?: return false
            kdPos = GLES20.glGetAttribLocation(kawaseDownProgram, "aFramePosition")
            kdTex = GLES20.glGetUniformLocation(kawaseDownProgram, "uTexSampler")
            kdHalfPixel = GLES20.glGetUniformLocation(kawaseDownProgram, "uHalfPixel")
            kdOffset = GLES20.glGetUniformLocation(kawaseDownProgram, "uOffset")
        }
        if (kawaseUpProgram == 0) {
            kawaseUpProgram = linkProgram(SeasonalShadersGlsl.SHARE_KAWASE_UP_SHADER) ?: return false
            kuPos = GLES20.glGetAttribLocation(kawaseUpProgram, "aFramePosition")
            kuTex = GLES20.glGetUniformLocation(kawaseUpProgram, "uTexSampler")
            kuHalfPixel = GLES20.glGetUniformLocation(kawaseUpProgram, "uHalfPixel")
            kuOffset = GLES20.glGetUniformLocation(kawaseUpProgram, "uOffset")
        }
        if (final2dProgram == 0) {
            final2dProgram = linkProgram(SeasonalShadersGlsl.SHARE_VIDEO_2D_FRAGMENT_SHADER) ?: return false
            fPos = GLES20.glGetAttribLocation(final2dProgram, "aFramePosition")
            fTex = GLES20.glGetUniformLocation(final2dProgram, "uTexSampler")
            fRes = GLES20.glGetUniformLocation(final2dProgram, "u_resolution")
            fTime = GLES20.glGetUniformLocation(final2dProgram, "u_time")
            fCropScale = GLES20.glGetUniformLocation(final2dProgram, "u_cropScale")
            fDim = GLES20.glGetUniformLocation(final2dProgram, "u_dimFactor")
            fTint = GLES20.glGetUniformLocation(final2dProgram, "u_tintColor")
            fTintStrength = GLES20.glGetUniformLocation(final2dProgram, "u_tintStrength")
            fSnowBack = GLES20.glGetUniformLocation(final2dProgram, "u_snowBackStrength")
            fSeed = GLES20.glGetUniformLocation(final2dProgram, "u_seed")
        }
        val newL1W = (width / 2).coerceAtLeast(64)
        val newL1H = (height / 2).coerceAtLeast(64)
        if (l1Fbo == 0 || l1W != newL1W || l1H != newL1H) {
            releaseBlurFbos()
            l1W = newL1W; l1H = newL1H
            l2W = (l1W / 2).coerceAtLeast(32); l2H = (l1H / 2).coerceAtLeast(32)
            l3W = (l2W / 2).coerceAtLeast(24); l3H = (l2H / 2).coerceAtLeast(24)
            l4W = (l3W / 2).coerceAtLeast(16); l4H = (l3H / 2).coerceAtLeast(16)
            val pair1 = createFboTarget(l1W, l1H); l1Fbo = pair1.first; l1Tex = pair1.second
            val pair2 = createFboTarget(l2W, l2H); l2Fbo = pair2.first; l2Tex = pair2.second
            val pair3 = createFboTarget(l3W, l3H); l3Fbo = pair3.first; l3Tex = pair3.second
            val pair4 = createFboTarget(l4W, l4H); l4Fbo = pair4.first; l4Tex = pair4.second
        }
        return l1Fbo != 0 && l2Fbo != 0 && l3Fbo != 0 && l4Fbo != 0
    }

    private fun createFboTarget(w: Int, h: Int): Pair<Int, Int> {
        val texIds = IntArray(1)
        GLES20.glGenTextures(1, texIds, 0)
        val tex = texIds[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        val fboIds = IntArray(1)
        GLES20.glGenFramebuffers(1, fboIds, 0)
        val fbo = fboIds[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return fbo to tex
    }

    private fun releaseBlurFbos() {
        if (l1Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l1Fbo), 0); l1Fbo = 0 }
        if (l1Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l1Tex), 0); l1Tex = 0 }
        if (l2Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l2Fbo), 0); l2Fbo = 0 }
        if (l2Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l2Tex), 0); l2Tex = 0 }
        if (l3Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l3Fbo), 0); l3Fbo = 0 }
        if (l3Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l3Tex), 0); l3Tex = 0 }
        if (l4Fbo != 0) { GLES20.glDeleteFramebuffers(1, intArrayOf(l4Fbo), 0); l4Fbo = 0 }
        if (l4Tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(l4Tex), 0); l4Tex = 0 }
        l1W = 0; l1H = 0; l2W = 0; l2H = 0; l3W = 0; l3H = 0; l4W = 0; l4H = 0
    }

    private fun compileShader(type: Int, src: String): Int? {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Video OES shader compile error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return null
        }
        return shader
    }

    private fun releaseGl() {
        releaseBlurFbos()
        videoSurface?.release()
        videoSurface = null
        videoSurfaceTexture?.release()
        videoSurfaceTexture = null
        if (oesTexId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0)
            oesTexId = 0
        }
        if (oesBlitProgram != 0) { GLES20.glDeleteProgram(oesBlitProgram); oesBlitProgram = 0 }
        if (kawaseDownProgram != 0) { GLES20.glDeleteProgram(kawaseDownProgram); kawaseDownProgram = 0 }
        if (kawaseUpProgram != 0) { GLES20.glDeleteProgram(kawaseUpProgram); kawaseUpProgram = 0 }
        if (final2dProgram != 0) { GLES20.glDeleteProgram(final2dProgram); final2dProgram = 0 }
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}
