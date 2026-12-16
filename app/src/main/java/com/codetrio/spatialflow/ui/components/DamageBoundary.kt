package com.codetrio.spatialflow.ui.components

import android.graphics.RenderNode
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas

@RequiresApi(Build.VERSION_CODES.Q)
private fun createDamageNode(width: Int, height: Int): RenderNode =
    RenderNode("DamageBoundary").apply {
        setPosition(0, 0, width, height)
        setClipToBounds(true)
    }

@RequiresApi(Build.VERSION_CODES.Q)
private fun beginDamageRecording(node: Any): android.graphics.Canvas =
    (node as RenderNode).beginRecording()

@RequiresApi(Build.VERSION_CODES.Q)
private fun endDamageRecording(node: Any) {
    (node as RenderNode).endRecording()
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun drawDamageNode(canvas: android.graphics.Canvas, node: Any) {
    canvas.drawRenderNode(node as RenderNode)
}

/**
 * Isolates continuously animating subtrees (such as equalizer bars or loading skeletons)
 * inside a bounded [RenderNode] (`setClipToBounds(true)` on API 29+).
 *
 * Without this boundary, Compose layers clip by outline so HWUI treats any animation tick as
 * dirtying the entire window, forcing full-screen backdrop/Haze layers to re-record every frame.
 */
fun Modifier.damageBoundary(): Modifier =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        this
    } else {
        this
            .drawWithCache {
                val width = size.width.toInt()
                val height = size.height.toInt()
                val node: Any? = if (width > 0 && height > 0) createDamageNode(width, height) else null
                onDrawWithContent {
                    val target = drawContext.canvas
                    if (node == null || !target.nativeCanvas.isHardwareAccelerated) {
                        drawContent()
                        return@onDrawWithContent
                    }
                    drawContext.canvas = Canvas(beginDamageRecording(node))
                    try {
                        drawContent()
                    } finally {
                        drawContext.canvas = target
                        endDamageRecording(node)
                    }
                    drawDamageNode(target.nativeCanvas, node)
                }
            }
            .graphicsLayer()
    }
