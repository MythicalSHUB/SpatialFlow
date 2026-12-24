package com.codetrio.spatialflow.ui.library.recap.story.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Single monotonic time base shared across the Recap story opener and final card
 * so the scrolling `"SPATIALFLOW"` word plane moves continuously without jumps.
 */
object RecapWordClock {
    private val epochNanos: Long = System.nanoTime()
    fun secondsNow(): Double = (System.nanoTime() - epochNanos) / 1_000_000_000.0
    fun secondsAt(frameNanos: Long): Double = (frameNanos - epochNanos) / 1_000_000_000.0
}

private class CachedWordTile(
    val shaderBrush: ShaderBrush,
    val renderScale: Float,
    val tileWidth: Float,
    val imageHeight: Float,
    val capCenterY: Float,
    val pitchPx: Float
)

/** Mutable holder remembered once so `ColorFilter.tint` is only allocated when RGB actually changes. */
private class FilterHolder(
    var color: Color = Color.Unspecified,
    var filter: ColorFilter? = null
)

/**
 * Renders alternating-direction endless rows of a giant background word using
 * a single `0.28×` pre-rendered `ImageBitmap` + `ImageShader(Repeated, Clamp)`.
 * Emits **1 draw call per visible row** instead of 2–4 `drawImage` blits per row.
 */
@Composable
fun SharedGiantWordBackdrop(
    word: String = "SPATIALFLOW",
    seconds: () -> Double,
    color: () -> Color,
    rotationDeg: () -> Float = { 90f },
    centerXFrac: () -> Float = { 0.86f },
    centerYFrac: () -> Float = { 0.50f },
    rowHalfCount: Int = 0,
    rowFill: (rowIndex: Int) -> Float = { if (it == 0) 1f else 0f },
    fontSizeDp: Float = 154f,
    speedDpPerSec: Float = 26f,
    fontFamily: FontFamily = GoogleSansFlexRecapWide,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val tile = remember(word, fontSizeDp, fontFamily, measurer, density) {
        val fontPx = with(density) { fontSizeDp.dp.toPx() }
        val renderScale = 0.28f
        val sizePx = fontPx * renderScale
        val style = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Black,
            fontSize = (sizePx / density.density / density.fontScale).sp,
            letterSpacing = (-0.03).em,
            color = Color.White
        )
        val layout = measurer.measure(
            text = word.uppercase(),
            style = style,
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Visible
        )
        val textW = layout.size.width.coerceAtLeast(1)
        val gapW = (sizePx * 0.24f).roundToInt().coerceAtLeast(1)
        val paddedW = textW + gapW
        val h = layout.size.height.coerceAtLeast(1)
        val image = ImageBitmap(paddedW, h)
        CanvasDrawScope().draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = androidx.compose.ui.graphics.Canvas(image),
            size = Size(paddedW.toFloat(), h.toFloat())
        ) {
            drawText(layout)
        }
        val capCenter = (layout.firstBaseline - 0.727f * sizePx * 0.5f) / renderScale
        CachedWordTile(
            shaderBrush = ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Clamp)),
            renderScale = renderScale,
            tileWidth = paddedW / renderScale,
            imageHeight = h.toFloat(),
            capCenterY = capCenter,
            pitchPx = 0.727f * fontPx * 1.18f
        )
    }

    val filterHolder = remember { FilterHolder() }

    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        val c = color()
        if (c.alpha <= 0.004f) return@Canvas
        val opaqueRgb = c.copy(alpha = 1f)
        if (opaqueRgb != filterHolder.color) {
            filterHolder.color = opaqueRgb
            filterHolder.filter = ColorFilter.tint(opaqueRgb, BlendMode.SrcIn)
        }
        val secs = seconds()
        val rot = rotationDeg()
        val baseSpeed = speedDpPerSec.dp.toPx()
        val span = hypot(size.width, size.height) * 1.25f
        val halfSpan = span * 0.5f
        val invScale = 1f / tile.renderScale
        val rowDrawH = tile.imageHeight * invScale
        val localSpanW = span * tile.renderScale

        withTransform({
            translate(size.width * centerXFrac(), size.height * centerYFrac())
            rotate(rot, pivot = Offset.Zero)
        }) {
            for (idx in -rowHalfCount..rowHalfCount) {
                val fill = rowFill(idx).coerceIn(0f, 1f)
                if (fill <= 0.004f) continue
                val top = idx * tile.pitchPx - tile.capCenterY
                if (top + rowDrawH < -halfSpan || top > halfSpan) continue

                val dir = if (idx % 2 == 0) -1.0 else 1.0
                val rowSpeed = baseSpeed * (1.0 + 0.16 * ((idx + 6) % 3))
                val phase = (((secs * rowSpeed) % tile.tileWidth) * dir).toFloat()
                val rowAlpha = (c.alpha * fill).coerceIn(0f, 1f)

                withTransform({
                    translate(phase, top)
                    scale(invScale, invScale, pivot = Offset.Zero)
                }) {
                    drawRect(
                        brush = tile.shaderBrush,
                        topLeft = Offset((-halfSpan - phase) * tile.renderScale, 0f),
                        size = Size(localSpanW, tile.imageHeight),
                        alpha = rowAlpha,
                        colorFilter = filterHolder.filter
                    )
                }
            }
        }
    }
}
