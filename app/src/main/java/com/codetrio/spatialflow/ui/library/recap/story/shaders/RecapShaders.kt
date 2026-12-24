package com.codetrio.spatialflow.ui.library.recap.story.shaders

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Choreographer
import android.view.TextureView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.floor

/**
 * Offscreen-rendered OpenGL ES 3.0 ring frame supplied during PNG slide export on API < 33
 * so saved images include the exact shader backdrop instead of a blank TextureView/SurfaceView.
 */
val LocalRecapExportRippleFrame = compositionLocalOf<ImageBitmap?> { null }

/**
 * AGSL vertical 3-stop gradient with Interleaved Gradient Noise (IGN) dithering
 * to completely eliminate 8-bit color banding.
 */
private const val GRADIENT_AGSL = """
uniform float2 uResolution;
layout(color) uniform half4 uTopColor;
layout(color) uniform half4 uMidColor;
layout(color) uniform half4 uBottomColor;
uniform float uMidStop;

half4 main(float2 fragCoord) {
    float y = clamp(fragCoord.y / max(uResolution.y, 1.0), 0.0, 1.0);
    float4 topC = float4(uTopColor);
    float4 midC = float4(uMidColor);
    float4 botC = float4(uBottomColor);
    float4 col = y < uMidStop
        ? mix(topC, midC, y / max(uMidStop, 0.001))
        : mix(midC, botC, (y - uMidStop) / max(1.0 - uMidStop, 0.001));
    float ign = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715))));
    col.rgb += (ign - 0.5) * (1.25 / 255.0);
    return half4(clamp(col, 0.0, 1.0));
}
"""

/**
 * High-precision AGSL layered concentric rounded-rectangle ring tunnel shader (API 33+):
 * - Native physical pixel resolution
 * - Pixel-accurate Euclidean SDF anti-aliasing
 * - 8 layered concentric rings with crisp specular edge + tight glow + silky wide bloom
 * - Subtle center artwork halo + radial depth vignette
 * - Interleaved Gradient Noise (IGN) dithering (zero color banding)
 */
private const val NESTED_RIPPLE_AGSL = """
uniform float2 uResolution;
uniform float uPhase;
uniform float uTiltRad;
layout(color) uniform half4 uEdgeColor;
layout(color) uniform half4 uCoreColor;
layout(color) uniform half4 uBaseColor;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 center = uResolution * 0.5;
    float2 p = fragCoord - center;
    float cs = cos(uTiltRad);
    float sn = sin(uTiltRad);
    float2 rp = float2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);

    float refW = min(uResolution.x, uResolution.y * 0.5625);
    float refH = refW / 0.5625;
    float minDim = min(uResolution.x, uResolution.y);
    float2 baseHalf = float2(refW * 0.235, refH * 0.132);
    float cornerR = refW * 0.056;
    float ringSpacing = refW * 0.135;
    float d = sdRoundedBox(rp, baseHalf, cornerR);

    // Exact Euclidean SDF pixel width for clean anti-aliased edges on API 33+
    float aa = 1.15;
    float strokeHalf = max(refW * 0.0042, 1.35);
    float tightGlowW = ringSpacing * 0.125;
    float wideGlowW = ringSpacing * 0.52;
    float phaseFrac = fract(uPhase);

    float ringLine = 0.0;
    float ringGlow = 0.0;
    float innerWave = 0.0;

    for (int i = 0; i < 8; i++) {
        float fi = float(i);
        float offset = (fi + phaseFrac) * ringSpacing - ringSpacing * 0.45;
        float dist = d - offset;
        float absDist = abs(dist);

        // Birth fade at center & graceful fade near outer edges
        float lifeIn = smoothstep(-ringSpacing * 0.65, ringSpacing * 0.18, offset);
        float lifeOut = 1.0 - smoothstep(ringSpacing * 5.2, ringSpacing * 7.6, offset);
        float layerWeight = lifeIn * lifeOut * (0.58 + 0.42 * (1.0 - fi / 8.0));

        // 1. Crisp anti-aliased core ring stroke
        float edge = 1.0 - smoothstep(strokeHalf - aa, strokeHalf + aa, absDist);
        ringLine = max(ringLine, edge * layerWeight);

        // 2. Tight luminous bloom halo hugging each ring
        float tight = exp(-(absDist * absDist) / max(tightGlowW * tightGlowW, 1.0));
        ringGlow = max(ringGlow, tight * layerWeight * 0.72);

        // 3. Soft silky asymmetric inner tail for the "pop" depth illusion
        float tailDist = max(-dist, 0.0) / max(wideGlowW, 1.0);
        float tail = exp(-(tailDist * sqrt(tailDist + 0.0001)));
        float outerFall = exp(-(max(dist, 0.0) / max(ringSpacing * 0.22, 1.0)));
        innerWave = max(innerWave, (dist > 0.0 ? outerFall : tail) * layerWeight * 0.66);
    }

    float4 edgeC = float4(uEdgeColor);
    float4 coreC = float4(uCoreColor);
    float4 baseC = float4(uBaseColor);

    float4 col = mix(coreC, baseC, clamp(innerWave * 0.62, 0.0, 1.0));
    col = mix(col, edgeC, clamp(ringGlow * 0.56 + innerWave * 0.34, 0.0, 1.0));
    col = mix(col, edgeC, clamp(ringLine * 0.96, 0.0, 1.0));

    // Soft glowing cradle directly behind the centered artwork
    float centerAura = exp(-(max(d + ringSpacing * 0.12, 0.0) / max(ringSpacing * 0.85, 1.0)));
    col = mix(col, baseC, clamp(centerAura * 0.55, 0.0, 1.0));

    // Subtle radial edge vignette for stronger headline legibility
    float vignette = smoothstep(0.55, 1.25, length(p / max(minDim, 1.0)));
    col.rgb = mix(col.rgb, coreC.rgb * 0.90, vignette * 0.24);

    // Interleaved Gradient Noise dithering to prevent 8-bit gradient banding
    float ign = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715))));
    col.rgb += (ign - 0.5) * (1.25 / 255.0);

    return half4(clamp(col, 0.0, 1.0));
}
"""

private const val RIPPLE_GLSL_VERT = """#version 300 es
layout(location = 0) in vec2 aPos;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

/**
 * High-precision OpenGL ES 3.0 ring shader (API 25–32 live TextureView + offscreen export pbuffer).
 * Uses `precision highp float`, `fwidth(d)` analytical anti-aliasing, 8 layered rings with soft
 * glow/bloom, and Interleaved Gradient Noise dithering matching [NESTED_RIPPLE_AGSL] 1:1.
 */
private const val RIPPLE_GLSL_FRAG = """#version 300 es
precision highp float;
uniform vec2 uResolution;
uniform float uPhase;
uniform float uTiltRad;
uniform float uFlipY;
uniform vec4 uEdgeColor;
uniform vec4 uCoreColor;
uniform vec4 uBaseColor;
out vec4 outColor;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

void main() {
    float fy = uFlipY > 0.5 ? (uResolution.y - gl_FragCoord.y) : gl_FragCoord.y;
    vec2 fragCoord = vec2(gl_FragCoord.x, fy);
    vec2 center = uResolution * 0.5;
    vec2 p = fragCoord - center;
    float cs = cos(uTiltRad);
    float sn = sin(uTiltRad);
    vec2 rp = vec2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);

    float refW = min(uResolution.x, uResolution.y * 0.5625);
    float refH = refW / 0.5625;
    float minDim = min(uResolution.x, uResolution.y);
    vec2 baseHalf = vec2(refW * 0.235, refH * 0.132);
    float cornerR = refW * 0.056;
    float ringSpacing = refW * 0.135;
    float d = sdRoundedBox(rp, baseHalf, cornerR);

    float aa = max(fwidth(d), 1.0);
    float strokeHalf = max(refW * 0.0042, 1.35);
    float tightGlowW = ringSpacing * 0.125;
    float wideGlowW = ringSpacing * 0.52;
    float phaseFrac = fract(uPhase);

    float ringLine = 0.0;
    float ringGlow = 0.0;
    float innerWave = 0.0;

    for (int i = 0; i < 8; i++) {
        float fi = float(i);
        float offset = (fi + phaseFrac) * ringSpacing - ringSpacing * 0.45;
        float dist = d - offset;
        float absDist = abs(dist);

        float lifeIn = smoothstep(-ringSpacing * 0.65, ringSpacing * 0.18, offset);
        float lifeOut = 1.0 - smoothstep(ringSpacing * 5.2, ringSpacing * 7.6, offset);
        float layerWeight = lifeIn * lifeOut * (0.58 + 0.42 * (1.0 - fi / 8.0));

        float edge = 1.0 - smoothstep(strokeHalf - aa, strokeHalf + aa, absDist);
        ringLine = max(ringLine, edge * layerWeight);

        float tight = exp(-(absDist * absDist) / max(tightGlowW * tightGlowW, 1.0));
        ringGlow = max(ringGlow, tight * layerWeight * 0.72);

        float tailDist = max(-dist, 0.0) / max(wideGlowW, 1.0);
        float tail = exp(-(tailDist * sqrt(tailDist + 0.0001)));
        float outerFall = exp(-(max(dist, 0.0) / max(ringSpacing * 0.22, 1.0)));
        innerWave = max(innerWave, (dist > 0.0 ? outerFall : tail) * layerWeight * 0.66);
    }

    vec4 col = mix(uCoreColor, uBaseColor, clamp(innerWave * 0.62, 0.0, 1.0));
    col = mix(col, uEdgeColor, clamp(ringGlow * 0.56 + innerWave * 0.34, 0.0, 1.0));
    col = mix(col, uEdgeColor, clamp(ringLine * 0.96, 0.0, 1.0));

    float centerAura = exp(-(max(d + ringSpacing * 0.12, 0.0) / max(ringSpacing * 0.85, 1.0)));
    col = mix(col, uBaseColor, clamp(centerAura * 0.55, 0.0, 1.0));

    float vignette = smoothstep(0.55, 1.25, length(p / max(minDim, 1.0)));
    col.rgb = mix(col.rgb, uCoreColor.rgb * 0.90, vignette * 0.24);

    float ign = fract(52.9829189 * fract(dot(fragCoord, vec2(0.06711056, 0.00583715))));
    col.rgb += (ign - 0.5) * (1.25 / 255.0);

    outColor = clamp(col, 0.0, 1.0);
}
"""

@Composable
fun RecapGradientBackdrop(
    topColor: Color,
    midColor: Color,
    bottomColor: Color,
    midStop: Float = 0.52f,
    modifier: Modifier = Modifier
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslGradientBackdrop(topColor, midColor, bottomColor, midStop, modifier)
    } else {
        Box(
            modifier = modifier.fillMaxSize().drawWithCache {
                val brush = Brush.verticalGradient(
                    0f to topColor,
                    midStop.coerceIn(0.05f, 0.95f) to midColor,
                    1f to bottomColor
                )
                onDrawBehind { drawRect(brush) }
            }
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslGradientBackdrop(
    topColor: Color,
    midColor: Color,
    bottomColor: Color,
    midStop: Float,
    modifier: Modifier
) {
    val shader = remember { RuntimeShader(GRADIENT_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Box(
        modifier = modifier.fillMaxSize().drawWithCache {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setColorUniform("uTopColor", topColor.toArgbInt())
            shader.setColorUniform("uMidColor", midColor.toArgbInt())
            shader.setColorUniform("uBottomColor", bottomColor.toArgbInt())
            shader.setFloatUniform("uMidStop", midStop.coerceIn(0.05f, 0.95f))
            onDrawBehind { drawRect(brush) }
        }
    )
}

@Composable
fun NestedRectRippleShaderBackdrop(
    phase: () -> Float,
    edgeColor: Color,
    coreColor: Color,
    baseColor: Color,
    tiltDegrees: Float = RecapMotion.RIPPLE_TILT_DEGREES,
    preferCanvasFallback: Boolean = false,
    modifier: Modifier = Modifier
) {
    val exportFrame = LocalRecapExportRippleFrame.current
    if (exportFrame != null) {
        Image(
            bitmap = exportFrame,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize()
        )
        return
    }
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            AgslRippleBackdrop(phase, edgeColor, coreColor, baseColor, tiltDegrees, modifier)
        }
        !preferCanvasFallback -> {
            OpenGlRippleBackdrop(phase, edgeColor, coreColor, baseColor, tiltDegrees, modifier)
        }
        else -> {
            CanvasRippleFallback(phase, edgeColor, coreColor, baseColor, tiltDegrees, modifier)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslRippleBackdrop(
    phase: () -> Float,
    edgeColor: Color,
    coreColor: Color,
    baseColor: Color,
    tiltDegrees: Float,
    modifier: Modifier
) {
    val shader = remember { RuntimeShader(NESTED_RIPPLE_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }
    val tiltRad = remember(tiltDegrees) { (-tiltDegrees * PI / 180.0).toFloat() }
    Box(
        modifier = modifier.fillMaxSize().drawWithCache {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uTiltRad", tiltRad)
            shader.setColorUniform("uEdgeColor", edgeColor.toArgbInt())
            shader.setColorUniform("uCoreColor", coreColor.toArgbInt())
            shader.setColorUniform("uBaseColor", baseColor.toArgbInt())
            onDrawBehind {
                shader.setFloatUniform("uPhase", phase())
                drawRect(brush)
            }
        }
    )
}

@Composable
private fun CanvasRippleFallback(
    phase: () -> Float,
    edgeColor: Color,
    coreColor: Color,
    baseColor: Color,
    tiltDegrees: Float,
    modifier: Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(coreColor)
        val w = size.width
        val h = size.height
        val refW = minOf(w, h * (9f / 16f))
        val refH = refW * (16f / 9f)
        val spacing = refW * 0.135f
        val rawP = phase()
        val p = rawP - floor(rawP)
        rotate(degrees = -tiltDegrees, pivot = center) {
            for (i in 7 downTo 0) {
                val expand = (i + p) * spacing
                val rw = refW * 0.47f + expand * 2f
                val rh = refH * 0.264f + expand * 2f
                val topLeft = Offset((w - rw) * 0.5f, (h - rh) * 0.5f)
                val corner = CornerRadius(refW * 0.056f + expand * 0.18f)
                val layerColor = if (i == 0) baseColor else edgeColor
                val alphaFactor = (1f - i / 9f).coerceIn(0.25f, 1f)
                drawRoundRect(
                    color = layerColor.copy(alpha = 0.22f * alphaFactor),
                    topLeft = topLeft,
                    size = Size(rw, rh),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = edgeColor.copy(alpha = 0.30f * alphaFactor),
                    topLeft = topLeft,
                    size = Size(rw, rh),
                    cornerRadius = corner,
                    style = Stroke(width = spacing * 0.20f)
                )
                drawRoundRect(
                    color = edgeColor.copy(alpha = 0.90f * alphaFactor),
                    topLeft = topLeft,
                    size = Size(rw, rh),
                    cornerRadius = corner,
                    style = Stroke(width = (refW * 0.008f).coerceAtLeast(2f))
                )
            }
        }
    }
}

/**
 * Display-refresh-rate synced OpenGL ES 3.0 ring renderer hosted in a [TextureView]
 * (matching `ShareEglShaderView.kt`): native resolution, zero Compose recomposition,
 * lifecycle-aware pause/resume, and clean cross-scene transition compositing.
 */
@Composable
private fun OpenGlRippleBackdrop(
    phase: () -> Float,
    edgeColor: Color,
    coreColor: Color,
    baseColor: Color,
    tiltDegrees: Float,
    modifier: Modifier
) {
    val tiltRad = remember(tiltDegrees) { (-tiltDegrees * PI / 180.0).toFloat() }
    val latestPhase = rememberUpdatedState(phase)
    val latestTilt = rememberUpdatedState(tiltRad)
    val latestEdge = rememberUpdatedState(edgeColor)
    val latestCore = rememberUpdatedState(coreColor)
    val latestBase = rememberUpdatedState(baseColor)
    val lifecycleOwner = LocalLifecycleOwner.current

    val renderer = remember {
        RippleTextureEglRenderer(
            phaseProvider = { latestPhase.value() },
            tiltProvider = { latestTilt.value },
            edgeProvider = { latestEdge.value },
            coreProvider = { latestCore.value },
            baseProvider = { latestBase.value }
        )
    }

    LaunchedEffect(edgeColor, coreColor, baseColor, tiltRad) {
        renderer.markDirty()
    }

    DisposableEffect(lifecycleOwner, renderer) {
        val observer = LifecycleEventObserver { _, _ ->
            renderer.setRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        renderer.setRunning(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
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
        modifier = modifier.fillMaxSize()
    )
}

private class RippleTextureEglRenderer(
    private val phaseProvider: () -> Float,
    private val tiltProvider: () -> Float,
    private val edgeProvider: () -> Color,
    private val coreProvider: () -> Color,
    private val baseProvider: () -> Color
) : TextureView.SurfaceTextureListener {

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0

    private var locResolution = -1
    private var locPhase = -1
    private var locTiltRad = -1
    private var locFlipY = -1
    private var locEdgeColor = -1
    private var locCoreColor = -1
    private var locBaseColor = -1

    private var width = 1
    private var height = 1
    private val running = AtomicBoolean(false)
    private val dirty = AtomicBoolean(true)
    private var surfaceReady = false
    private var frameScheduled = false
    private var destroyed = false

    private val quadBuffer: FloatBuffer = createQuadBuffer()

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
        val thread = HandlerThread("RecapRippleEgl").apply { start() }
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
            // Native screen resolution — zero downscaling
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
        val cfgAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, cfgAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            return false
        }
        val config = configs[0] ?: return false
        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
        )
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false
        eglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, config, surface, intArrayOf(EGL14.EGL_NONE), 0
        )
        if (eglSurface == EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    private fun initProgram(): Boolean {
        val prog = linkRippleProgram() ?: return false
        program = prog
        locResolution = GLES30.glGetUniformLocation(prog, "uResolution")
        locPhase = GLES30.glGetUniformLocation(prog, "uPhase")
        locTiltRad = GLES30.glGetUniformLocation(prog, "uTiltRad")
        locFlipY = GLES30.glGetUniformLocation(prog, "uFlipY")
        locEdgeColor = GLES30.glGetUniformLocation(prog, "uEdgeColor")
        locCoreColor = GLES30.glGetUniformLocation(prog, "uCoreColor")
        locBaseColor = GLES30.glGetUniformLocation(prog, "uBaseColor")
        return true
    }

    private fun drawSingleFrame() {
        if (!surfaceReady || program == 0 || eglSurface == EGL14.EGL_NO_SURFACE) return
        val edge = edgeProvider()
        val core = coreProvider()
        val base = baseProvider()
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(program)
        GLES30.glUniform2f(locResolution, width.toFloat(), height.toFloat())
        GLES30.glUniform1f(locPhase, phaseProvider())
        GLES30.glUniform1f(locTiltRad, tiltProvider())
        GLES30.glUniform1f(locFlipY, 1f)
        GLES30.glUniform4f(locEdgeColor, edge.red, edge.green, edge.blue, edge.alpha)
        GLES30.glUniform4f(locCoreColor, core.red, core.green, core.blue, core.alpha)
        GLES30.glUniform4f(locBaseColor, base.red, base.green, base.blue, base.alpha)
        quadBuffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadBuffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    private fun releaseGl() {
        if (program != 0) {
            GLES30.glDeleteProgram(program)
            program = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }
    }
}

/**
 * Renders the exact OpenGL ES 3.0 ring shader into an offscreen ARGB_8888 [Bitmap]
 * via an EGL14 pbuffer so gallery exports on API 25–32 include full GL ring fidelity.
 */
internal fun renderRippleFrameBitmap(
    width: Int,
    height: Int,
    phase: Float,
    tiltDegrees: Float,
    edgeColor: Color,
    coreColor: Color,
    baseColor: Color
): Bitmap? {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    var display = EGL14.EGL_NO_DISPLAY
    var context = EGL14.EGL_NO_CONTEXT
    var surface = EGL14.EGL_NO_SURFACE
    var program = 0
    return try {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return null
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(display, ver, 0, ver, 1)) return null
        val cfgAttribs = intArrayOf(
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(display, cfgAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            return null
        }
        val cfg = configs[0] ?: return null
        context = EGL14.eglCreateContext(
            display, cfg, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
        )
        if (context == EGL14.EGL_NO_CONTEXT) return null
        surface = EGL14.eglCreatePbufferSurface(
            display, cfg,
            intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE), 0
        )
        if (surface == EGL14.EGL_NO_SURFACE) return null
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null

        program = linkRippleProgram() ?: return null
        GLES30.glViewport(0, 0, w, h)
        GLES30.glUseProgram(program)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uResolution"), w.toFloat(), h.toFloat())
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uPhase"), phase)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uTiltRad"), (-tiltDegrees * PI / 180.0).toFloat())
        // glReadPixels reads row 0 from bottom; uFlipY=0 makes top of bitmap match top of screen
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFlipY"), 0f)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(program, "uEdgeColor"), edgeColor.red, edgeColor.green, edgeColor.blue, edgeColor.alpha)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(program, "uCoreColor"), coreColor.red, coreColor.green, coreColor.blue, coreColor.alpha)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(program, "uBaseColor"), baseColor.red, baseColor.green, baseColor.blue, baseColor.alpha)

        val quad = createQuadBuffer()
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quad)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glFinish()

        val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        pixels.rewind()
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(pixels) }
    } catch (_: Throwable) {
        null
    } finally {
        if (program != 0) GLES30.glDeleteProgram(program)
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
        }
    }
}

private fun linkRippleProgram(): Int? {
    val vs = compileGlShader(GLES30.GL_VERTEX_SHADER, RIPPLE_GLSL_VERT) ?: return null
    val fs = compileGlShader(GLES30.GL_FRAGMENT_SHADER, RIPPLE_GLSL_FRAG) ?: run {
        GLES30.glDeleteShader(vs)
        return null
    }
    val prog = GLES30.glCreateProgram()
    GLES30.glAttachShader(prog, vs)
    GLES30.glAttachShader(prog, fs)
    GLES30.glLinkProgram(prog)
    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
    val linked = IntArray(1)
    GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linked, 0)
    if (linked[0] == 0) {
        GLES30.glDeleteProgram(prog)
        return null
    }
    return prog
}

private fun compileGlShader(type: Int, src: String): Int? {
    val shader = GLES30.glCreateShader(type)
    GLES30.glShaderSource(shader, src)
    GLES30.glCompileShader(shader)
    val compiled = IntArray(1)
    GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
    if (compiled[0] == 0) {
        GLES30.glDeleteShader(shader)
        return null
    }
    return shader
}

private fun createQuadBuffer(): FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
    .order(ByteOrder.nativeOrder())
    .asFloatBuffer()
    .apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        position(0)
    }

private fun Color.toArgbInt(): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    val r = (red.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    val g = (green.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    val b = (blue.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}
