package com.codetrio.spatialflow.ui.library.recap.story.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Target portrait aspect ratio for all Music Recap foreground layouts & MP4 export.
 */
const val RECAP_STAGE_ASPECT_RATIO = 9f / 16f

/**
 * Computes the largest undistorted `9:16` rectangle fitting strictly inside
 * [parentWidth] × [parentHeight] using uniform width-scaled framing
 * so tall `20:9` / `21:9` phones never stretch cards, rings, or captions vertically.
 */
fun fitRecapStage9x16Size(parentWidth: Float, parentHeight: Float): Size {
    val safeW = parentWidth.coerceAtLeast(1f)
    val safeH = parentHeight.coerceAtLeast(1f)
    val parentRatio = safeW / safeH
    return if (parentRatio > RECAP_STAGE_ASPECT_RATIO) {
        Size(safeH * RECAP_STAGE_ASPECT_RATIO, safeH)
    } else {
        Size(safeW, safeW / RECAP_STAGE_ASPECT_RATIO)
    }
}

/**
 * Computes the fitted `9:16` rectangle in parent-local pixel coordinates.
 */
fun fitRecapStage9x16Rect(parentWidth: Float, parentHeight: Float): Rect {
    val stage = fitRecapStage9x16Size(parentWidth, parentHeight)
    val left = (parentWidth - stage.width) * 0.5f
    val top = (parentHeight - stage.height) * 0.5f
    return Rect(left, top, left + stage.width, top + stage.height)
}

/**
 * Sizing helper specifically for `TitleRingScene` and `FinalShareCardScene` so tall
 * `20:9` / `21:9` phones preserve the full dramatic vertical ring fill (~85% of height,
 * matching `009.png`) without squishing into the middle 66%, while `1080×1920` exports
 * remain exact `9:16` and tablets/landscape stay pillar-fitted at `9:16`.
 */
fun fitTitleRingStageSize(parentWidth: Float, parentHeight: Float): Size {
    val safeW = parentWidth.coerceAtLeast(1f)
    val safeH = parentHeight.coerceAtLeast(1f)
    val parentRatio = safeW / safeH
    return if (parentRatio > RECAP_STAGE_ASPECT_RATIO) {
        Size(safeH * RECAP_STAGE_ASPECT_RATIO, safeH)
    } else {
        Size(safeW, minOf(safeH, safeW * 2.18f))
    }
}

fun Modifier.fitTitleRingStage(): Modifier = this.layout { measurable, constraints ->
    val parentW = constraints.maxWidth
    val parentH = constraints.maxHeight
    if (parentW <= 0 || parentH <= 0 || parentW == Constraints.Infinity || parentH == Constraints.Infinity) {
        val p = measurable.measure(constraints)
        return@layout layout(p.width, p.height) { p.place(0, 0) }
    }
    val stage = fitTitleRingStageSize(parentW.toFloat(), parentH.toFloat())
    val stageW = stage.width.roundToInt().coerceIn(1, parentW)
    val stageH = stage.height.roundToInt().coerceIn(1, parentH)
    val placeable = measurable.measure(Constraints.fixed(stageW, stageH))
    layout(parentW, parentH) {
        placeable.place((parentW - stageW) / 2, (parentH - stageH) / 2)
    }
}

/**
 * Measures the child to the largest undistorted `9:16` box inside parent constraints
 * and places it centered without clipping siblings or forcing black bars on backdrops.
 *
 * Place full-bleed backgrounds (gradients, shaders, giant word planes, full-bleed mosaics)
 * outside this modifier, and place cards, rings, outline frames, and headlines inside it.
 */
fun Modifier.fitRecapStage9x16(): Modifier = this.layout { measurable, constraints ->
    val parentW = constraints.maxWidth
    val parentH = constraints.maxHeight
    if (parentW <= 0 || parentH <= 0 || parentW == Constraints.Infinity || parentH == Constraints.Infinity) {
        val p = measurable.measure(constraints)
        return@layout layout(p.width, p.height) { p.place(0, 0) }
    }
    val stage = fitRecapStage9x16Size(parentW.toFloat(), parentH.toFloat())
    val stageW = stage.width.roundToInt().coerceIn(1, parentW)
    val stageH = stage.height.roundToInt().coerceIn(1, parentH)
    val placeable = measurable.measure(Constraints.fixed(stageW, stageH))
    layout(parentW, parentH) {
        placeable.place((parentW - stageW) / 2, (parentH - stageH) / 2)
    }
}
