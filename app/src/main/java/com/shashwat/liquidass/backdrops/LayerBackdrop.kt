package com.shashwat.liquidass.backdrops

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import com.shashwat.liquidass.Backdrop
import com.shashwat.liquidass.internal.InverseLayerScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

private val DefaultOnDraw: ContentDrawScope.() -> Unit = { drawContent() }

/** 0 = record whenever the source content changes, so the glass moves in lock-step with what is behind it. */
const val LayerBackdropDefaultIntervalMillis: Long = 0L

@Composable
fun rememberLayerBackdrop(
    graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
    minIntervalMillis: Long = LayerBackdropDefaultIntervalMillis,
    onDraw: ContentDrawScope.() -> Unit = DefaultOnDraw
): LayerBackdrop {
    return remember(graphicsLayer, minIntervalMillis, onDraw) {
        LayerBackdrop(graphicsLayer, minIntervalMillis, onDraw)
    }
}

private val RecordingMarker = Any()

@Stable
class LayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    val minIntervalMillis: Long = LayerBackdropDefaultIntervalMillis,
    internal val onDraw: ContentDrawScope.() -> Unit
) : Backdrop {

    override val isCoordinatesDependent: Boolean = true

    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    /** Window position of the source; glass copies bake the offset to it, so they re-record when it moves. */
    internal var layerPosition: Offset by mutableStateOf(Offset.Unspecified)

    /** Read-only window position of the source for external downscaled progressive blur consumers. */
    val sourceWindowPosition: Offset get() = layerPosition

    /** True while the source layer is currently recording. */
    val isRecording: Boolean get() = recordingInProgress

    /**
     * Plain field on purpose: it is written and read from the draw phase, and as snapshot state it
     * invalidated the very draw that wrote it, which kept the whole backdrop re-recording every frame.
     */
    internal var recordingInProgress: Boolean = false

    /**
     * Set once a glass surface tried to sample this backdrop from inside its own recording. Such a
     * source cannot use the single-pass record-and-composite path (the glass would draw blank on
     * screen), so it falls back to draw-then-record for good. Plain field, written in draw.
     */
    internal var sampledFromInside: Boolean = false

    /** Number of glass surfaces sampling this backdrop. Snapshot state so the source starts recording on first use. */
    private var consumers: Int by mutableIntStateOf(0)

    internal val hasConsumers: Boolean get() = consumers > 0

    override fun onConsumerAttached() {
        consumers++
    }

    override fun onConsumerDetached() {
        if (consumers > 0) consumers--
    }

    // While the source itself is being recorded, glass drawn inside it sees nothing; that copy must not be cached.
    override fun inputsKey(): Any? = if (recordingInProgress) RecordingMarker else layerCoordinates to layerPosition

    private var inverseLayerScope: InverseLayerScope? = null

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        if (recordingInProgress) {
            sampledFromInside = true
            return
        }
        val coordinates = coordinates ?: return
        val layerCoordinates = layerCoordinates ?: return
        if (!layerCoordinates.isAttached || !coordinates.isAttached) return
        withTransform({
            if (layerBlock != null) {
                with(obtainInverseLayerScope()) { inverseTransform(density, layerBlock) }
            }
            val offset =
                try {
                    layerCoordinates.localPositionOf(coordinates)
                } catch (_: Exception) {
                    // TODO: outer transformations lead to wrong position calculation
                    coordinates.positionInWindow() - layerCoordinates.positionInWindow()
                }
            translate(-offset.x, -offset.y)
        }) {
            drawLayer(graphicsLayer)
        }
    }

    private fun obtainInverseLayerScope(): InverseLayerScope {
        return inverseLayerScope?.apply { reset() }
            ?: InverseLayerScope().also { inverseLayerScope = it }
    }
}
