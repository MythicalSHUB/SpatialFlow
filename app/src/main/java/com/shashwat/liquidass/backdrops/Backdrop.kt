package com.shashwat.liquidass.backdrops

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.shashwat.liquidass.Backdrop

@Immutable
private class Backdrop(
    val backdrop: Backdrop,
    val onDraw: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit
) : Backdrop {

    override val isCoordinatesDependent: Boolean = backdrop.isCoordinatesDependent

    override fun onConsumerAttached() = backdrop.onConsumerAttached()

    override fun onConsumerDetached() = backdrop.onConsumerDetached()

    // Custom draw hooks can depend on anything, so this wrapper is never treated as unchanged.
    override fun inputsKey(): Any? = Any()

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        onDraw { with(backdrop) { drawBackdrop(density, coordinates, layerBlock) } }
    }
}

/** [backdrop] drawn through [onDraw] (e.g. with a film laid over it). */
@Composable
fun rememberBackdrop(
    backdrop: com.shashwat.liquidass.Backdrop,
    onDraw: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit
): com.shashwat.liquidass.Backdrop {
    return remember(backdrop, onDraw) {
        Backdrop(backdrop, onDraw)
    }
}
