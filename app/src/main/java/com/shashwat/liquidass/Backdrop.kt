package com.shashwat.liquidass

import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density

interface Backdrop {

    val isCoordinatesDependent: Boolean

    /**
     * Called when a glass surface starts / stops sampling this backdrop. Layer backed backdrops use it to
     * record their source content only while somebody actually looks at it.
     */
    fun onConsumerAttached() {}

    fun onConsumerDetached() {}

    /**
     * Describes everything (besides size and position) that the content recorded from this backdrop depends
     * on. A glass surface re-records its copy of the backdrop only when this value, its size or its position
     * changed. Reading snapshot state here is intended: the draw is invalidated when that state changes.
     * `null` means "nothing to track".
     */
    fun inputsKey(): Any? = null

    fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)? = null
    )
}
