package com.shashwat.liquidass

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.shashwat.liquidass.backdrops.LayerBackdrop
import com.shashwat.liquidass.highlight.Highlight
import com.shashwat.liquidass.highlight.HighlightElement
import com.shashwat.liquidass.internal.ShapeProvider
import com.shashwat.liquidass.internal.recordLayer
import com.shashwat.liquidass.shadow.InnerShadow
import com.shashwat.liquidass.shadow.InnerShadowElement
import com.shashwat.liquidass.shadow.Shadow
import com.shashwat.liquidass.shadow.ShadowElement
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private val DefaultHighlight = { Highlight.Default }
private val DefaultShadow = { Shadow.Default }
private val DefaultOnDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() }

fun Modifier.drawPlainBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    staticKey: Any? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null,
    fpsLimit: Float = 0f,
    backdropScale: Float = 1f
): Modifier {
    val shapeProvider = ShapeProvider(shape)
    return this
        .then(
            if (layerBlock != null) {
                Modifier.graphicsLayer(layerBlock)
            } else {
                Modifier
            }
        )
        .then(
            DrawBackdropElement(
                backdrop = backdrop,
                shapeProvider = shapeProvider,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawBehind = onDrawBehind,
                onDrawBackdrop = onDrawBackdrop,
                onDrawSurface = onDrawSurface,
                onDrawFront = onDrawFront,
                staticKey = staticKey,
                fpsLimit = fpsLimit,
                backdropScale = backdropScale.coerceIn(0.05f, 1f)
            )
        )
}

fun Modifier.drawBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    highlight: (() -> Highlight?)? = DefaultHighlight,
    shadow: (() -> Shadow?)? = DefaultShadow,
    innerShadow: (() -> InnerShadow?)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null,
    fpsLimit: Float = 0f,
    backdropScale: Float = 1f
): Modifier {
    val shapeProvider = ShapeProvider(shape)
    return this
        .then(
            if (layerBlock != null) {
                Modifier.graphicsLayer(layerBlock)
            } else {
                Modifier
            }
        )
        .then(
            if (innerShadow != null) {
                InnerShadowElement(
                    shapeProvider = shapeProvider,
                    shadow = innerShadow
                )
            } else {
                Modifier
            }
        )
        .then(
            if (shadow != null) {
                ShadowElement(
                    shapeProvider = shapeProvider,
                    shadow = shadow
                )
            } else {
                Modifier
            }
        )
        .then(
            if (highlight != null) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = highlight
                )
            } else {
                Modifier
            }
        )
        .then(
            DrawBackdropElement(
                backdrop = backdrop,
                shapeProvider = shapeProvider,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawBehind = onDrawBehind,
                onDrawBackdrop = onDrawBackdrop,
                onDrawSurface = onDrawSurface,
                onDrawFront = onDrawFront,
                fpsLimit = fpsLimit,
                backdropScale = backdropScale.coerceIn(0.05f, 1f)
            )
        )
}

private class DrawBackdropElement(
    val backdrop: Backdrop,
    val shapeProvider: ShapeProvider,
    val effects: BackdropEffectScope.() -> Unit,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val exportedBackdrop: LayerBackdrop?,
    val onDrawBehind: (DrawScope.() -> Unit)?,
    val onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    val onDrawSurface: (DrawScope.() -> Unit)?,
    val onDrawFront: (DrawScope.() -> Unit)?,
    val staticKey: Any? = null,
    val fpsLimit: Float = 0f,
    val backdropScale: Float = 1f
) : ModifierNodeElement<DrawBackdropNode>() {

    override fun create(): DrawBackdropNode {
        return DrawBackdropNode(
            backdrop = backdrop,
            shapeProvider = shapeProvider,
            effects = effects,
            layerBlock = layerBlock,
            exportedBackdrop = exportedBackdrop,
            onDrawBehind = onDrawBehind,
            onDrawBackdrop = onDrawBackdrop,
            onDrawSurface = onDrawSurface,
            onDrawFront = onDrawFront,
            staticKey = staticKey,
            fpsLimit = fpsLimit,
            backdropScale = backdropScale
        )
    }

    override fun update(node: DrawBackdropNode) {
        node.updateFrom(this)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawBackdrop"
        properties["backdrop"] = backdrop
        properties["shapeProvider"] = shapeProvider
        properties["effects"] = effects
        properties["layerBlock"] = layerBlock
        properties["exportedBackdrop"] = exportedBackdrop
        properties["onDrawBehind"] = onDrawBehind
        properties["onDrawBackdrop"] = onDrawBackdrop
        properties["onDrawSurface"] = onDrawSurface
        properties["onDrawFront"] = onDrawFront
        properties["staticKey"] = staticKey
        properties["fpsLimit"] = fpsLimit
        properties["backdropScale"] = backdropScale
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DrawBackdropElement) return false

        if (backdrop != other.backdrop) return false
        if (shapeProvider != other.shapeProvider) return false
        if (effects != other.effects) return false
        if (layerBlock != other.layerBlock) return false
        if (exportedBackdrop != other.exportedBackdrop) return false
        if (onDrawBehind != other.onDrawBehind) return false
        if (onDrawBackdrop != other.onDrawBackdrop) return false
        if (onDrawSurface != other.onDrawSurface) return false
        if (onDrawFront != other.onDrawFront) return false
        if (staticKey != other.staticKey) return false
        if (fpsLimit != other.fpsLimit) return false
        if (backdropScale != other.backdropScale) return false

        return true
    }

    override fun hashCode(): Int {
        var result = backdrop.hashCode()
        result = 31 * result + shapeProvider.hashCode()
        result = 31 * result + effects.hashCode()
        result = 31 * result + (layerBlock?.hashCode() ?: 0)
        result = 31 * result + (exportedBackdrop?.hashCode() ?: 0)
        result = 31 * result + (onDrawBehind?.hashCode() ?: 0)
        result = 31 * result + onDrawBackdrop.hashCode()
        result = 31 * result + (onDrawSurface?.hashCode() ?: 0)
        result = 31 * result + (onDrawFront?.hashCode() ?: 0)
        result = 31 * result + (staticKey?.hashCode() ?: 0)
        result = 31 * result + fpsLimit.hashCode()
        result = 31 * result + backdropScale.hashCode()
        return result
    }
}

private class DrawBackdropNode(
    var backdrop: Backdrop,
    var shapeProvider: ShapeProvider,
    var effects: BackdropEffectScope.() -> Unit,
    var layerBlock: (GraphicsLayerScope.() -> Unit)?,
    var exportedBackdrop: LayerBackdrop?,
    var onDrawBehind: (DrawScope.() -> Unit)?,
    var onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    var onDrawSurface: (DrawScope.() -> Unit)?,
    var onDrawFront: (DrawScope.() -> Unit)?,
    var staticKey: Any? = null,
    var fpsLimit: Float = 0f,
    var backdropScale: Float = 1f
) : LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode, ObserverModifierNode, Modifier.Node() {

    private val effectScope =
        object : BackdropEffectScopeImpl() {

            override val shape: Shape get() = shapeProvider.innerShape
        }

    private var graphicsLayer: GraphicsLayer? = null

    private val layoutLayerBlock: GraphicsLayerScope.() -> Unit = {
        clip = true
        shape = shapeProvider.shape
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }

    private var layoutCoordinates: LayoutCoordinates? = null

    // The backdrop is recorded again when the position in window changes, not on every relayout
    private var positionInWindow by mutableStateOf(Offset.Unspecified)

    private var padding by mutableFloatStateOf(0f)

    private var lastRecordedKey: Any? = null
    private var hasRecorded: Boolean = false
    private var lastRecordedSize: IntSize = IntSize.Zero
    private var lastRecordUptimeMs: Long = 0L
    private var lastRecordedBackdrop: Backdrop? = null
    private var lastRecordedInputs: Any? = null
    private var lastRecordedPosition: Offset = Offset.Unspecified
    private var lastRecordedPadding: Float = 0f
    private var lastRecordedDensity: Float = 0f
    private var lastRecordedScale: Float = 1f
    private var trailingJob: Job? = null
    private var consumerBackdrop: Backdrop? = null

    /**
     * Applies a new element. Compose calls this on every recomposition that produced a non-equal element, so only
     * the parts that really changed rebuild the render effect or invalidate the draw.
     */
    fun updateFrom(element: DrawBackdropElement) {
        val effectsChanged = effects != element.effects || shapeProvider != element.shapeProvider ||
                backdropScale != element.backdropScale
        val drawChanged = effectsChanged ||
                backdrop !== element.backdrop ||
                layerBlock != element.layerBlock ||
                onDrawBehind != element.onDrawBehind ||
                onDrawBackdrop != element.onDrawBackdrop ||
                onDrawSurface != element.onDrawSurface ||
                onDrawFront != element.onDrawFront ||
                fpsLimit != element.fpsLimit ||
                backdropScale != element.backdropScale

        backdrop = element.backdrop
        shapeProvider = element.shapeProvider
        effects = element.effects
        layerBlock = element.layerBlock
        if (exportedBackdrop != element.exportedBackdrop) {
            exportedBackdrop?.layerCoordinates = null
            exportedBackdrop = element.exportedBackdrop
        }
        onDrawBehind = element.onDrawBehind
        onDrawBackdrop = element.onDrawBackdrop
        onDrawSurface = element.onDrawSurface
        onDrawFront = element.onDrawFront
        fpsLimit = element.fpsLimit
        backdropScale = element.backdropScale
        if (staticKey != element.staticKey) {
            staticKey = element.staticKey
            resetStaticCache()
        }
        registerConsumers()
        if (effectsChanged) invalidateDrawCache()
        if (drawChanged) invalidateDraw()
    }

    private fun registerConsumers() {
        if (!isAttached) return
        if (consumerBackdrop !== backdrop) {
            consumerBackdrop?.onConsumerDetached()
            consumerBackdrop = backdrop
            backdrop.onConsumerAttached()
        }
    }

    private fun releaseConsumers() {
        consumerBackdrop?.onConsumerDetached()
        consumerBackdrop = null
    }

    fun resetStaticCache() {
        hasRecorded = false
        lastRecordedKey = null
        lastRecordedSize = IntSize.Zero
        lastRecordUptimeMs = 0L
        lastRecordedBackdrop = null
        lastRecordedInputs = null
    }

    private val recordBackdropBlock: (DrawScope.() -> Unit) = {
        val canvas = drawContext.canvas
        val padding = padding
        positionInWindow

        val scale = backdropScale

        if (padding != 0f) {
            canvas.translate(padding, padding)
        }
        // Record at a fraction of the resolution: the effect chain then touches far fewer pixels.
        if (scale != 1f) {
            canvas.scale(scale, scale)
        }
        onDrawBackdrop {
            with(backdrop) {
                drawBackdrop(
                    density = effectScope,
                    coordinates = layoutCoordinates,
                    layerBlock = layerBlock
                )
            }
        }
        if (scale != 1f) {
            canvas.scale(1f / scale, 1f / scale)
        }
        if (padding != 0f) {
            canvas.translate(-padding, -padding)
        }
    }

    private val drawBackdropLayer: DrawScope.() -> Unit = {
        val layer = graphicsLayer
        if (layer != null) {
            val padding = padding
            val scale = backdropScale
            val currentSize = IntSize(
                // Round UP: truncating left the layer up to 1/scale px short of the surface, which showed as a
                // thin unblurred seam on the right/bottom edge and shifted the lens shader's size uniform.
                (kotlin.math.ceil(size.width * scale).toInt() + kotlin.math.ceil(padding).toInt() * 2).coerceAtLeast(1),
                (kotlin.math.ceil(size.height * scale).toInt() + kotlin.math.ceil(padding).toInt() * 2).coerceAtLeast(1)
            )

            val minIntervalMs = when {
                fpsLimit in 1f..35f -> 32L
                fpsLimit in 36f..70f -> 12L
                else -> 0L
            }
            val now = android.os.SystemClock.uptimeMillis()
            val sinceLast = now - lastRecordUptimeMs
            val isThrottled = minIntervalMs > 0L && hasRecorded && sinceLast < minIntervalMs
            if (isThrottled && trailingJob?.isActive != true) {
                // Record once more when the interval has passed, so the last frame is never left stale.
                trailingJob = coroutineScope.launch {
                    delay(minIntervalMs - sinceLast)
                    invalidateDraw()
                }
            }

            // Tracked reads: they keep this draw subscribed to the state that decides whether we must re-record.
            val inputs = backdrop.inputsKey()
            val position = positionInWindow
            val density = effectScope.density

            // The recorded copy only references the shared source layer, so it stays valid while these are equal.
            val unchanged = hasRecorded &&
                    layerBlock == null &&
                    onDrawBackdrop === DefaultOnDrawBackdrop &&
                    lastRecordedBackdrop === backdrop &&
                    lastRecordedInputs == inputs &&
                    lastRecordedPosition == position &&
                    lastRecordedPadding == padding &&
                    lastRecordedDensity == density &&
                    lastRecordedScale == scale &&
                    lastRecordedSize == currentSize

            val isStatic = staticKey != null
            val needsRecord = !unchanged && !isThrottled &&
                    (!isStatic || !hasRecorded || lastRecordedKey != staticKey || lastRecordedSize != currentSize)

            if (needsRecord && currentSize.width > 0 && currentSize.height > 0) {
                recordLayer(
                    layer,
                    size = currentSize,
                    block = recordBackdropBlock
                )
                hasRecorded = true
                lastRecordedBackdrop = backdrop
                lastRecordedInputs = inputs
                lastRecordedPosition = position
                lastRecordedPadding = padding
                lastRecordedDensity = density
                lastRecordedScale = scale
                lastRecordUptimeMs = now
                lastRecordedKey = staticKey
                lastRecordedSize = currentSize
            }

            layer.topLeft =
                if (padding != 0f) IntOffset(-kotlin.math.ceil(padding).toInt(), -kotlin.math.ceil(padding).toInt())
                else IntOffset.Zero
            if (scale != 1f) {
                // Stretch the low-resolution layer back over the surface; the blur hides the upscale.
                scale(1f / scale, pivot = Offset.Zero) {
                    drawLayer(layer)
                }
            } else {
                drawLayer(layer)
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(IntOffset.Zero, layerBlock = layoutLayerBlock)
        }
    }

    override fun ContentDrawScope.draw() {
        if (effectScope.update(this, backdropScale)) {
            updateEffects()
        }

        onDrawBehind?.invoke(this)
        drawBackdropLayer()
        onDrawSurface?.invoke(this)
        drawContent()
        onDrawFront?.invoke(this)

        exportedBackdrop?.takeIf { it.hasConsumers }?.graphicsLayer?.let { layer ->
            recordLayer(layer) {
                onDrawBehind?.invoke(this)
                drawBackdropLayer()
                onDrawSurface?.invoke(this)
                onDrawFront?.invoke(this)
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            if (backdrop.isCoordinatesDependent) {
                layoutCoordinates = coordinates
                positionInWindow = coordinates.positionInWindow()
            } else {
                if (layoutCoordinates != null) {
                    layoutCoordinates = null
                    positionInWindow = Offset.Unspecified
                }
            }
            exportedBackdrop?.layerCoordinates = coordinates
        }
    }

    override fun onObservedReadsChanged() {
        invalidateDrawCache()
    }

    fun invalidateDrawCache() {
        observeEffects()
    }

    private fun observeEffects() {
        observeReads { updateEffects() }
    }

    private fun updateEffects() {
        if (!isRenderEffectSupported()) return

        effectScope.apply(effects)
        graphicsLayer?.renderEffect = effectScope.renderEffect
        padding = effectScope.padding
    }

    override fun onAttach() {
        val graphicsContext = requireGraphicsContext()
        graphicsLayer = graphicsContext.createGraphicsLayer()

        registerConsumers()
        observeEffects()
    }

    override fun onDetach() {
        trailingJob?.cancel()
        trailingJob = null
        releaseConsumers()
        val graphicsContext = requireGraphicsContext()
        graphicsLayer?.let { layer ->
            graphicsContext.releaseGraphicsLayer(layer)
            graphicsLayer = null
        }

        effectScope.reset()
        layoutCoordinates = null
        positionInWindow = Offset.Unspecified
        exportedBackdrop?.layerCoordinates = null
        resetStaticCache()
    }
}