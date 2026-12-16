package com.codetrio.spatialflow.ui.library.recap

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapTitle
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexRecapWide
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal val RefInk = Color(0xFF111318)
internal val RefAcidLime = Color(0xFFE7F77A)
internal val RefSky = Color(0xFF7EC8F8)
internal val RefPink = Color(0xFFF699B0)
internal val RefPaper = Color(0xFFF9FBFD)
internal val RefRankColors = listOf(
    Color(0xFFE7F77A), // #2 lime
    Color(0xFF9389F5), // #3 periwinkle
    Color(0xFFF25C54), // #4 coral red
    Color(0xFF39A7F5)  // #5 sky blue
)

internal class StarburstShape(
    private val points: Int = 11,
    private val innerRatio: Float = 0.68f
) : Shape {
    private val path = Path()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rx = cx
        val ry = cy
        val total = points * 2
        path.rewind()
        for (i in 0 until total) {
            val angle = (i * PI / points) - PI / 2.0
            val rScale = if (i % 2 == 0) 1f else innerRatio
            val x = cx + (cos(angle) * rx * rScale).toFloat()
            val y = cy + (sin(angle) * ry * rScale).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

internal val RefOvalShape: Shape = GenericShape { size, _ ->
    addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
}

/**
 * Bright airbrush pastel backdrop with subtle drifting sky/pink/mint clouds & optional faint checker grid.
 */
internal fun Modifier.refAirbrushBackdrop(
    topTint: Color = RefSky,
    bottomTint: Color = Color(0xFFD9EEFC),
    accentGlow: Color = RefPink,
    sway: () -> Float = { 0f },
    showChecker: Boolean = false
): Modifier = this.drawWithCache {
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val baseBrush = Brush.verticalGradient(
        colors = listOf(
            topTint.copy(alpha = 0.85f),
            Color(0xFFF4F8FC),
            bottomTint
        )
    )
    val cellPx = 18.dp.toPx()

    onDrawBehind {
        drawRect(baseBrush)
        val t = sway() * 0.45f
        val c1 = Offset(w * (0.20f + 0.12f * sin(t)), h * (0.18f + 0.08f * cos(t * 0.8f)))
        val c2 = Offset(w * (0.82f + 0.10f * cos(t * 0.7f)), h * (0.42f + 0.10f * sin(t)))
        val c3 = Offset(w * (0.35f + 0.12f * sin(t * 0.6f)), h * (0.80f + 0.06f * cos(t)))

        drawCircle(
            brush = Brush.radialGradient(listOf(topTint.copy(alpha = 0.55f), Color.Transparent), c1, w * 0.85f),
            center = c1,
            radius = w * 0.85f
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(accentGlow.copy(alpha = 0.36f), Color.Transparent), c2, w * 0.75f),
            center = c2,
            radius = w * 0.75f
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(topTint.copy(alpha = 0.42f), Color.Transparent), c3, w * 0.80f),
            center = c3,
            radius = w * 0.80f
        )

        if (showChecker) {
            val cols = (w / cellPx).roundToInt() + 1
            val rows = (h / cellPx).roundToInt() + 1
            val checkerColor = Color.White.copy(alpha = 0.16f)
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    if ((r + c) % 2 == 0) {
                        drawRect(
                            color = checkerColor,
                            topLeft = Offset(c * cellPx, r * cellPx),
                            size = Size(cellPx, cellPx)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2-row checkered frame border used around hero song cards.
 */
internal fun Modifier.refCheckerBorder(
    colorA: Color = RefPink,
    colorB: Color = Color(0xFFFFD6E0),
    borderWidth: Dp = 10.dp
): Modifier = this.drawWithCache {
    val bw = borderWidth.toPx()
    val cell = bw * 0.5f
    val w = size.width
    val h = size.height
    onDrawBehind {
        val cols = (w / cell).roundToInt().coerceAtLeast(1)
        val rows = (h / cell).roundToInt().coerceAtLeast(1)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val inBorder = r < 2 || r >= rows - 2 || c < 2 || c >= cols - 2
                if (inBorder) {
                    val col = if ((r + c) % 2 == 0) colorA else colorB
                    drawRect(col, Offset(c * cell, r * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}

/**
 * Collectible card radial sheen + side barcode/ruler ticks.
 */
internal fun Modifier.refCardSheenAndTicks(
    sheenColor: Color = RefSky,
    drawSideTicks: Boolean = true
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    val tickW = 14.dp.toPx()
    val tickStep = 5.dp.toPx()
    val strokeW = 1.4.dp.toPx()
    val pad = 12.dp.toPx()
    onDrawBehind {
        drawRect(Color.White)
        // Radial starburst sheen behind card content
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, sheenColor.copy(alpha = 0.42f), Color.White.copy(alpha = 0.92f)),
                center = Offset(w * 0.5f, h * 0.45f),
                radius = min(w, h) * 0.85f
            )
        )
        if (drawSideTicks) {
            val startY = h * 0.56f
            val endY = h - pad
            var y = startY
            while (y < endY) {
                drawLine(RefInk.copy(alpha = 0.72f), Offset(pad, y), Offset(pad + tickW, y), strokeWidth = strokeW)
                drawLine(RefInk.copy(alpha = 0.72f), Offset(w - pad - tickW, y), Offset(w - pad, y), strokeWidth = strokeW)
                y += tickStep
            }
        }
    }
}

/**
 * Crisp white oval pill with 1.5dp black outline, matching the reference headers.
 */
@Composable
internal fun RefOvalHeader(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 16.sp,
    horizontalPad: Dp = 24.dp,
    verticalPad: Dp = 8.dp
) {
    Surface(
        shape = RefOvalShape,
        color = Color.White,
        border = BorderStroke(1.5.dp, RefInk),
        shadowElevation = 2.dp,
        modifier = modifier
    ) {
        Text(
            text = text,
            fontFamily = GoogleSansFlexRecapWide,
            fontWeight = FontWeight.Black,
            fontSize = fontSize,
            letterSpacing = 0.4.sp,
            textAlign = TextAlign.Center,
            color = RefInk,
            modifier = Modifier.padding(horizontal = horizontalPad, vertical = verticalPad)
        )
    }
}

/**
 * Starburst sticker badge (acid-lime fill + crisp black border).
 */
@Composable
internal fun RefStarburstSticker(
    modifier: Modifier = Modifier,
    fillColor: Color = RefAcidLime,
    dashedBorder: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = remember { StarburstShape(points = 11, innerRatio = 0.70f) }
    Box(
        modifier = modifier.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = (outline as Outline.Generic).path
            val stroke = if (dashedBorder) {
                Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            } else {
                Stroke(width = 1.6.dp.toPx())
            }
            onDrawBehind {
                if (!dashedBorder) {
                    drawPath(path = path, color = fillColor)
                }
                drawPath(path = path, color = RefInk, style = stroke)
            }
        },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
