package com.shashwat.liquidass.backdrops

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import com.shashwat.liquidass.internal.recordLayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun Modifier.layerBackdrop(
    backdrop: LayerBackdrop,
    frozen: () -> Boolean = { false }
): Modifier = this then LayerBackdropElement(backdrop, frozen)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop,
    val frozen: () -> Boolean
) : ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode {
        return LayerBackdropNode(backdrop, frozen)
    }

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
        }
        node.frozen = frozen
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop) return false
        if (frozen != other.frozen) return false

        return true
    }

    override fun hashCode(): Int {
        return 31 * backdrop.hashCode() + frozen.hashCode()
    }
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop,
    var frozen: () -> Boolean
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {
    private var lastRecordUptimeMillis = 0L
    private var trailingJob: Job? = null

    override fun onAttach() {
        super.onAttach()
        lastRecordUptimeMillis = 0L
    }

    override fun ContentDrawScope.draw() {
        // Nobody samples this backdrop (solid mode, no glass on screen): plain draw, no layer at all.
        if (!backdrop.hasConsumers || backdrop.recordingInProgress || size.width < 1f || size.height < 1f) {
            drawContent()
            return
        }
        if (frozen()) {
            // Covered (e.g. by the full player): keep the last recording, draw the page directly.
            drawContent()
            return
        }
        val minInterval = backdrop.minIntervalMillis
        val now = android.os.SystemClock.uptimeMillis()
        val sinceLast = now - lastRecordUptimeMillis
        if (minInterval > 0L && lastRecordUptimeMillis != 0L && sinceLast < minInterval) {
            // Throttled: make sure the final state still gets recorded once the interval has passed.
            if (trailingJob?.isActive != true) {
                trailingJob = coroutineScope.launch {
                    delay(minInterval - sinceLast)
                    invalidateDraw()
                }
            }
            drawContent()
            return
        }
        lastRecordUptimeMillis = now

        if (backdrop.sampledFromInside) {
            // A glass surface lives inside the content it samples. It must be drawn to the screen
            // against the previous recording, so this source keeps the (two pass) draw-then-record.
            drawContent()
            record()
            return
        }

        // Record once and composite (BitChord's change to upstream). Upstream draws the content to
        // the screen and then draws all of it a second time into the layer, which put the entire
        // page through the draw pass twice on every frame (three times with nested sources).
        // Recording first and blitting the finished layer produces the same pixels off one pass.
        record()
        drawLayer(backdrop.graphicsLayer)
    }

    private fun ContentDrawScope.record() {
        backdrop.recordingInProgress = true
        try {
            recordLayer(backdrop.graphicsLayer) { backdrop.onDraw(this@record) }
        } finally {
            backdrop.recordingInProgress = false
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.layerCoordinates = coordinates
            val position = coordinates.positionInWindow()
            if (backdrop.layerPosition != position) backdrop.layerPosition = position
        }
    }

    override fun onDetach() {
        trailingJob?.cancel()
        trailingJob = null
        backdrop.layerCoordinates = null
    }
}
