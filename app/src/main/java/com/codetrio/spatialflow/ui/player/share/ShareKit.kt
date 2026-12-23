// ShareKit.kt
//
// Shared design tokens and visual elements for Lyrics Share:
// Row surfaces, gradient brushes, spring shake animations, and pressBounce touch physics.
// Lyrics share UI kit design & animation values.

package com.codetrio.spatialflow.ui.player.share

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val ShareMuted = Color(0xFF9A9AA0)
internal val MenuRowSurface = Color(0xFF242428)

// A picker row, shared with the flying line so it lands on exactly this.
internal val ShareRowCorner = 16.dp
internal val ShareRowPadH = 16.dp
internal val ShareRowFontSize = 15.sp
internal val ShareRowTextStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = FontWeight.SemiBold,
    fontSize = ShareRowFontSize,
    letterSpacing = (-0.3).sp,
    color = Color.Unspecified,
)

/** A picked line's fill: the cover's two strongest colours, side to side across [width]. */
internal fun pickedBrush(palette: List<Color>, width: Float = Float.POSITIVE_INFINITY): Brush {
    val a = palette.getOrNull(0) ?: Color(0xFF6366F1)
    val b = palette.getOrNull(1) ?: a.copy(alpha = 0.7f)
    return Brush.horizontalGradient(listOf(a, b), startX = 0f, endX = width)
}

/**
 * A picker row's surface: grey when free, filled with the cover's colours when picked, and only
 * outlined in them when picked past what a card holds.
 */
internal fun DrawScope.drawShareRowLook(
    fill: Float,
    outline: Float,
    palette: List<Color>,
    corner: Float,
    size: Size = this.size,
    alpha: Float = 1f,
) {
    val radius = CornerRadius(corner)
    drawRoundRect(MenuRowSurface, size = size, cornerRadius = radius, alpha = alpha)
    val brush = pickedBrush(palette, size.width)
    if (fill > 0f) drawRoundRect(brush, size = size, cornerRadius = radius, alpha = fill * alpha)
    if (outline > 0f) {
        val line = 2.dp.toPx()
        drawRoundRect(brush, size = size, cornerRadius = radius, alpha = 0.2f * outline * alpha)
        drawRoundRect(
            brush,
            topLeft = Offset(line / 2f, line / 2f),
            size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(corner - line / 2f),
            style = Stroke(line),
            alpha = outline * alpha,
        )
    }
    val free = (1f - fill - outline).coerceIn(0f, 1f)
    if (free > 0f) {
        drawRoundRect(Color.White.copy(alpha = 0.07f * free), size = size, cornerRadius = radius, style = Stroke(1.dp.toPx()), alpha = alpha)
    }
}

/** A quick side-to-side shake, for a tap that can't do anything. */
internal fun CoroutineScope.shake(offset: Animatable<Float, AnimationVector1D>) = launch {
    for (x in listOf(14f, -11f, 8f, -5f, 0f)) offset.animateTo(x, tween(45))
}

/**
 * Squishes under the finger and springs back with a little overshoot.
 * Implemented directly as a [Modifier.Node] (zero `@Composable` modifier overhead, full node reuse).
 */
fun Modifier.pressBounce(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.88f,
): Modifier = this then PressBounceElement(interactionSource, pressedScale)

private data class PressBounceElement(
    val interactionSource: InteractionSource,
    val pressedScale: Float,
) : ModifierNodeElement<PressBounceNode>() {
    override fun create() = PressBounceNode(interactionSource, pressedScale)

    override fun update(node: PressBounceNode) {
        node.updateParams(interactionSource, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressBounce"
        properties["pressedScale"] = pressedScale
    }
}

private class PressBounceNode(
    private var interactionSource: InteractionSource,
    private var pressedScale: Float,
) : LayoutModifierNode, Modifier.Node() {
    private val scale = Animatable(1f)
    private var collectJob: Job? = null

    override fun onAttach() {
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
    }

    fun updateParams(nextSource: InteractionSource, nextPressedScale: Float) {
        val sourceChanged = nextSource !== interactionSource
        interactionSource = nextSource
        pressedScale = nextPressedScale
        if (sourceChanged && isAttached) {
            startCollecting()
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        val source = interactionSource
        collectJob = coroutineScope.launch {
            var pressed = 0
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressed++
                        launch { scale.animateTo(pressedScale, spring(dampingRatio = 1f, stiffness = 1600f)) }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        pressed = (pressed - 1).coerceAtLeast(0)
                        if (pressed == 0) {
                            launch {
                                val target = pressedScale
                                if (scale.value > target + 0.03f) scale.animateTo(target, tween(70))
                                scale.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
        }
    }
}

