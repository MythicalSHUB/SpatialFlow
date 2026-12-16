package com.codetrio.spatialflow.ui.components

import android.app.ActivityManager
import android.content.Context
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositing
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.shashwat.liquidass.backdrops.LayerBackdrop
import androidx.compose.ui.layout.layout
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lightweight RenderNode backdrop state for progressive top fade blur (adapted from Mochy-Music GlassKit).
 * Typed as [Any?] to avoid NoClassDefFoundError on Android < 10 (API < 29).
 */
@Stable
class ExploreGlassState {
    var renderNode by mutableStateOf<Any?>(null)
    var rootPosition by mutableStateOf(Offset.Zero)
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun glassNodeFor(existing: Any?, width: Int, height: Int): Any =
    (existing as? RenderNode ?: RenderNode("ExploreGlassRoot")).apply {
        setPosition(0, 0, width, height)
    }

@RequiresApi(Build.VERSION_CODES.Q)
private fun glassNodeHasContent(node: Any): Boolean = (node as RenderNode).hasDisplayList()

@RequiresApi(Build.VERSION_CODES.Q)
private fun glassNodeBeginRecording(node: Any): android.graphics.Canvas =
    (node as RenderNode).beginRecording()

@RequiresApi(Build.VERSION_CODES.Q)
private fun glassNodeEndRecording(node: Any) {
    (node as RenderNode).endRecording()
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun android.graphics.Canvas.drawGlassNode(node: Any) {
    drawRenderNode(node as RenderNode)
}

/**
 * Records this container's display list into [state] ONLY when [isActive] returns true.
 * When at rest at the top of the feed (`!isActive()`), draws directly with zero overhead.
 */
fun Modifier.exploreGlassRoot(
    state: ExploreGlassState,
    isActive: () -> Boolean
): Modifier =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        this
    } else {
        this
            .onPlaced { state.rootPosition = it.positionInWindow() }
            .drawWithCache {
                val width = size.width.toInt()
                val height = size.height.toInt()
                val node: Any? = if (width > 0 && height > 0) glassNodeFor(state.renderNode, width, height) else null
                state.renderNode = node

                onDrawWithContent {
                    val targetCanvas = drawContext.canvas
                    if (node != null && isActive() && targetCanvas.nativeCanvas.isHardwareAccelerated) {
                        val nativeCanvas = glassNodeBeginRecording(node)
                        drawContext.canvas = Canvas(nativeCanvas)
                        try {
                            drawContent()
                        } finally {
                            drawContext.canvas = targetCanvas
                            glassNodeEndRecording(node)
                        }
                        if (glassNodeHasContent(node)) {
                            drawIntoCanvas { it.nativeCanvas.drawGlassNode(node) }
                        }
                    } else {
                        drawContent()
                    }
                }
            }
    }

private const val VariableBlurAgsl = """
uniform shader content;
uniform float2 dir;
uniform float2 size;
uniform float2 origin;
uniform float2 full;
uniform float maxRadius;
uniform float growDown;
uniform float across;
uniform float ramp;
uniform float preSigma;

half4 main(float2 p) {
    float2 g = (p + origin) / full;
    float along = clamp(mix(g.y, g.x, across), 0.0, 1.0);
    if (growDown < 0.5) { along = 1.0 - along; }
    float t = clamp(along / ramp, 0.0, 1.0);
    float r = maxRadius * t * t;
    float sigma = 0.57735 * r + 0.5;
    float rest = sigma * sigma - preSigma * preSigma;
    if (r < 0.5 || rest < 0.25) { return content.eval(p); }
    float stepPx = sqrt(rest) * 0.25;
    float4 sum = float4(0.0);
    float total = 0.0;
    for (int i = -12; i <= 12; i++) {
        float2 q = p + dir * (float(i) * stepPx);
        float inside = step(0.0, q.x) * step(q.x, size.x) * step(0.0, q.y) * step(q.y, size.y);
        float w = exp(-0.03125 * float(i * i)) * inside;
        sum += float4(content.eval(q)) * w;
        total += w;
    }
    return half4(sum / max(total, 0.0001));
}
"""

private object TopVariableBlurShader {
    var shader: Any? = null
}

private class TopEffectCache {
    var k = 0
    var maxRadius = -1f
    var full = Size.Zero
    var layerSize = IntSize.Zero
    var mask: Brush? = null
    var effect: RenderEffect? = null
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildProgressiveBlurEffect(
    cache: TopEffectCache,
    k: Int,
    maxRadius: Float,
    full: Size,
    layerSize: IntSize,
    mask: Brush?
): RenderEffect {
    val cached = cache.effect
    if (cached != null &&
        cache.k == k &&
        cache.maxRadius == maxRadius &&
        cache.full == full &&
        cache.layerSize == layerSize &&
        cache.mask == mask
    ) {
        return cached
    }

    val kf = k.toFloat()
    val strongestSigma = 0.57735f * maxRadius / kf + 0.5f
    val preSigma = (strongestSigma * 0.15f).takeIf { it >= 0.6f } ?: 0f

    val shader = (TopVariableBlurShader.shader as? RuntimeShader)
        ?: RuntimeShader(VariableBlurAgsl).also { TopVariableBlurShader.shader = it }

    shader.setFloatUniform("size", layerSize.width.toFloat(), layerSize.height.toFloat())
    shader.setFloatUniform("origin", 0f, 0f)
    shader.setFloatUniform("full", full.width / kf, full.height / kf)
    shader.setFloatUniform("maxRadius", maxRadius / kf)
    shader.setFloatUniform("growDown", 0f) // Top-heavy blur fading downward
    shader.setFloatUniform("across", 0f)
    shader.setFloatUniform("ramp", 1f)
    shader.setFloatUniform("preSigma", preSigma)

    shader.setFloatUniform("dir", 1f, 0f)
    val acrossPass = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
    shader.setFloatUniform("dir", 0f, 1f)
    val downPass = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")

    val firstPass = if (preSigma > 0f) {
        val preRadius = ((preSigma - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
        val pre = android.graphics.RenderEffect.createBlurEffect(preRadius, preRadius, Shader.TileMode.CLAMP)
        android.graphics.RenderEffect.createChainEffect(acrossPass, pre)
    } else {
        acrossPass
    }
    val blurred = android.graphics.RenderEffect.createChainEffect(downPass, firstPass)

    val maskShader = (mask as? ShaderBrush)?.createShader(Size(full.width / kf, full.height / kf))
    val result = if (maskShader != null) {
        android.graphics.RenderEffect.createBlendModeEffect(
            blurred,
            android.graphics.RenderEffect.createShaderEffect(maskShader),
            android.graphics.BlendMode.DST_IN
        )
    } else {
        blurred
    }.asComposeRenderEffect()

    cache.k = k
    cache.maxRadius = maxRadius
    cache.full = full
    cache.layerSize = layerSize
    cache.mask = mask
    cache.effect = result
    return result
}

@RequiresApi(Build.VERSION_CODES.S)
private fun buildApi31DownscaledBlurEffect(
    cache: TopEffectCache,
    k: Int,
    radius: Float,
    full: Size,
    mask: Brush?
): RenderEffect {
    val cached = cache.effect
    if (cached != null &&
        cache.k == k &&
        cache.maxRadius == radius &&
        cache.full == full &&
        cache.mask == mask
    ) {
        return cached
    }
    val r = (radius / k.toFloat()).coerceIn(1f, 54f)
    val blur = android.graphics.RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
    val maskShader = (mask as? ShaderBrush)?.createShader(Size(full.width / k, full.height / k))
    val result = if (maskShader != null) {
        android.graphics.RenderEffect.createBlendModeEffect(
            blur,
            android.graphics.RenderEffect.createShaderEffect(maskShader),
            android.graphics.BlendMode.DST_IN
        )
    } else {
        blur
    }.asComposeRenderEffect()

    cache.k = k
    cache.maxRadius = radius
    cache.full = full
    cache.mask = mask
    cache.effect = result
    return result
}

private fun Context.isLowRamForBlur(): Boolean {
    val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    return (info.totalMem / (1024L * 1024L)) < 4500L
}

private class FullSizeHolder {
    var width = 0
    var height = 0
}

private fun Modifier.downscaledTopLayout(downscale: Int, full: FullSizeHolder): Modifier =
    layout { measurable, constraints ->
        val k = downscale.coerceAtLeast(1)
        val fullWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val fullHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else 0
        full.width = fullWidth
        full.height = fullHeight
        val placeable = measurable.measure(
            Constraints.fixed((fullWidth + k - 1) / k, (fullHeight + k - 1) / k)
        )
        layout(fullWidth, fullHeight) { placeable.place(0, 0) }
    }

/**
 * Downscaled progressive top blur surface sampling [glassState].
 * Runs a single-pass downscaled AGSL progressive blur on Android 13+ (API 33+) and a
 * downscaled RenderEffect blur on Android 12 (API 31-32). Zero-op on Android < 12.
 */
@Composable
fun ProgressiveTopBlurSurface(
    glassState: ExploreGlassState? = null,
    maxBlurRadiusPx: Float,
    pageColor: Color,
    mask: Brush,
    modifier: Modifier = Modifier,
    layerBackdrop: LayerBackdrop? = null,
    isActive: Boolean = true,
    scrollInvalidator: () -> Int = { 0 }
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    if (glassState == null && layerBackdrop == null) return

    if (layerBackdrop != null && isActive) {
        DisposableEffect(layerBackdrop) {
            layerBackdrop.onConsumerAttached()
            onDispose { layerBackdrop.onConsumerDetached() }
        }
    }

    val context = LocalContext.current
    val downscale = remember(context, maxBlurRadiusPx) {
        if (context.isLowRamForBlur() || maxBlurRadiusPx >= 56f) 4 else 2
    }
    var surfacePos by remember { mutableStateOf(Offset.Zero) }
    val effectCache = remember { TopEffectCache() }
    val currentMaxRadius by rememberUpdatedState(maxBlurRadiusPx)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val layer = rememberGraphicsLayer()
        val frame = rememberGraphicsLayer()
        Box(
            modifier = modifier
                .clipToBounds()
                .onPlaced { surfacePos = it.positionInWindow() }
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        // Read scroll state in Draw phase so sibling scroll re-samples the backdrop without recomposition.
                        scrollInvalidator()
                        val full = size
                        if (full.width <= 1f || full.height <= 1f) return@drawBehind
                        val k = downscale.toFloat()
                        val layerSize = IntSize(
                            ceil(full.width / k).toInt().coerceAtLeast(1),
                            ceil(full.height / k).toInt().coerceAtLeast(1)
                        )
                        layer.record(layerSize) {
                            scale(1f / k, 1f / k, pivot = Offset.Zero) {
                                drawRect(color = pageColor, size = full)
                                if (layerBackdrop != null && !layerBackdrop.isRecording) {
                                    val srcPos = layerBackdrop.sourceWindowPosition
                                    val relX = if (srcPos.isSpecified) surfacePos.x - srcPos.x else 0f
                                    val relY = if (srcPos.isSpecified) surfacePos.y - srcPos.y else 0f
                                    translate(left = -relX, top = -relY) {
                                        drawLayer(layerBackdrop.graphicsLayer)
                                    }
                                } else {
                                    val node = glassState?.renderNode
                                    if (node != null && glassNodeHasContent(node)) {
                                        val relX = surfacePos.x - glassState.rootPosition.x
                                        val relY = surfacePos.y - glassState.rootPosition.y
                                        translate(left = -relX, top = -relY) {
                                            drawIntoCanvas { it.nativeCanvas.drawGlassNode(node) }
                                        }
                                    }
                                }
                            }
                        }
                        layer.renderEffect = buildProgressiveBlurEffect(
                            cache = effectCache,
                            k = downscale,
                            maxRadius = currentMaxRadius,
                            full = full,
                            layerSize = layerSize,
                            mask = mask
                        )
                        layer.clip = true
                        layer.compositingStrategy = LayerCompositing.Auto

                        frame.record(layerSize) { drawLayer(layer) }
                        frame.compositingStrategy = LayerCompositing.Offscreen
                        frame.pivotOffset = Offset.Zero
                        frame.scaleX = k
                        frame.scaleY = k
                        frame.topLeft = IntOffset.Zero
                        frame.clip = true
                        drawLayer(frame)
                    }
            )
        }
    } else {
        val fullHolder = remember { FullSizeHolder() }
        Box(
            modifier = modifier
                .clipToBounds()
                .onPlaced { surfacePos = it.positionInWindow() }
        ) {
            Canvas(
                modifier = Modifier
                    .downscaledTopLayout(downscale, fullHolder)
                    .graphicsLayer {
                        val k = downscale.toFloat()
                        scaleX = k
                        scaleY = k
                        transformOrigin = TransformOrigin(0f, 0f)
                        renderEffect = buildApi31DownscaledBlurEffect(
                            cache = effectCache,
                            k = downscale,
                            radius = currentMaxRadius,
                            full = Size(fullHolder.width.toFloat(), fullHolder.height.toFloat()),
                            mask = mask
                        )
                        clip = true
                    }
            ) {
                val k = downscale.toFloat()
                scrollInvalidator()
                val fullSize = Size(fullHolder.width.toFloat(), fullHolder.height.toFloat())
                scale(1f / k, 1f / k, pivot = Offset.Zero) {
                    drawRect(color = pageColor, size = fullSize)
                    if (layerBackdrop != null && !layerBackdrop.isRecording) {
                        val srcPos = layerBackdrop.sourceWindowPosition
                        val relX = if (srcPos.isSpecified) surfacePos.x - srcPos.x else 0f
                        val relY = if (srcPos.isSpecified) surfacePos.y - srcPos.y else 0f
                        translate(left = -relX, top = -relY) {
                            drawLayer(layerBackdrop.graphicsLayer)
                        }
                    } else {
                        val node = glassState?.renderNode
                        if (node != null && glassNodeHasContent(node)) {
                            val relX = surfacePos.x - glassState.rootPosition.x
                            val relY = surfacePos.y - glassState.rootPosition.y
                            translate(left = -relX, top = -relY) {
                                drawIntoCanvas { it.nativeCanvas.drawGlassNode(node) }
                            }
                        }
                    }
                }
            }
        }
    }
}
