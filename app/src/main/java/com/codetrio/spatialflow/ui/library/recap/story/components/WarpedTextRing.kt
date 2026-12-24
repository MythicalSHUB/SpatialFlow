package com.codetrio.spatialflow.ui.library.recap.story.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.codetrio.spatialflow.R
import kotlin.math.roundToInt

/**
 * Loads the bundled SIL OFL Unbounded Black Typeface once for crisp vector Ring glyphs.
 */
@Composable
fun rememberRecapDisplayTypeface(): Typeface {
    val context = LocalContext.current
    return remember(context) {
        ResourcesCompat.getFont(context, R.font.recap_unbounded_black) ?: Typeface.DEFAULT_BOLD
    }
}

private data class RingPathKey(
    val yearPrefix: String,
    val yearSuffix: String,
    val sideWord: String,
    val widthPx: Int,
    val heightPx: Int,
    val cardWidthFrac: Float,
    val cardHeightFrac: Float,
    val isSquareCard: Boolean,
    val ringWidthFrac: Float,
    val ringHeightFrac: Float,
    val centerYFrac: Float,
    val typefaceId: Int
)

private class CachedRingPaths(
    val topPath: Path,
    val bottomPath: Path,
    val leftPath: Path,
    val rightPath: Path,
    val sideBandMax: Float,
    val emblemCx: Float,
    val emblemCy: Float,
    val emblemRadius: Float
)

/**
 * Bounded LRU cache so Scene 3, Scene 4 wireframe, and Scene 13 share geometry in ~0.01 ms.
 */
private val RingPathCache = LruCache<RingPathKey, CachedRingPaths>(6)

/**
 * Sculptural, un-warped "20 / RECAP / RECAP / 26" ring framing a 1:1 square (or portrait) card:
 * - Zero UV mesh cutting or broken letter outlines: every glyph uses clean uniform vector scale.
 * - Top `"20"` & bottom `"26"` place each digit on a symmetrical arched cradle with gentle opposing
 *   tilt (`-9°` / `+9°` top, `+7°` / `-7°` bottom) hugging the card corners cleanly while staying
 *   safely clear of top chrome icons (`ringTop >= 0.145H`) and bottom action buttons.
 * - Left & right `"RECAP"` strips align tightly within `[cardTop..cardBottom]` with zero overlap.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StadiumTitleRing(
    yearPrefix: String = "20",
    yearSuffix: String = "26",
    sideWord: String = "RECAP",
    inkColor: Color,
    cutoutColor: Color,
    cardWidthFrac: Float,
    cardHeightFrac: Float,
    isSquareCard: Boolean = true,
    ringWidthFrac: Float,
    ringHeightFrac: Float,
    centerYFrac: Float = 0.5f,
    outlineOnly: Boolean = false,
    outlineStrokeDp: Float = 1.2f,
    pinwheelRotationDeg: Float = 0f,
    showPinwheel: Boolean = false,
    emblemPolygon: RoundedPolygon = MaterialShapes.Sunny,
    modifier: Modifier = Modifier
) {
    val typeface = rememberRecapDisplayTypeface()

    Canvas(
        modifier = modifier.fillMaxSize().fitTitleRingStage().drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val key = RingPathKey(
                yearPrefix = yearPrefix,
                yearSuffix = yearSuffix,
                sideWord = sideWord,
                widthPx = w.roundToInt(),
                heightPx = h.roundToInt(),
                cardWidthFrac = cardWidthFrac,
                cardHeightFrac = cardHeightFrac,
                isSquareCard = isSquareCard,
                ringWidthFrac = ringWidthFrac,
                ringHeightFrac = ringHeightFrac,
                centerYFrac = centerYFrac,
                typefaceId = System.identityHashCode(typeface)
            )
            val paths = synchronized(RingPathCache) {
                RingPathCache.get(key) ?: buildCleanRingPaths(
                    w = w,
                    h = h,
                    yearPrefix = yearPrefix,
                    yearSuffix = yearSuffix,
                    sideWord = sideWord,
                    typeface = typeface,
                    cardWidthFrac = cardWidthFrac,
                    cardHeightFrac = cardHeightFrac,
                    isSquareCard = isSquareCard,
                    ringWidthFrac = ringWidthFrac,
                    ringHeightFrac = ringHeightFrac,
                    centerYFrac = centerYFrac
                ).also { RingPathCache.put(key, it) }
            }

            val emblemPath = if (showPinwheel && !outlineOnly) {
                buildMaterialEmblemPath(paths.emblemRadius, emblemPolygon)
            } else {
                null
            }
            val outlineStyle = Stroke(
                width = outlineStrokeDp.dp.toPx(),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round
            )
            val cutoutStroke = Stroke(
                width = (paths.emblemRadius * 0.24f).coerceAtLeast(4f),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round
            )

            onDrawBehind {
                if (outlineOnly) {
                    drawPath(paths.topPath, inkColor, style = outlineStyle)
                    drawPath(paths.bottomPath, inkColor, style = outlineStyle)
                    drawPath(paths.leftPath, inkColor, style = outlineStyle)
                    drawPath(paths.rightPath, inkColor, style = outlineStyle)
                } else {
                    drawPath(paths.topPath, inkColor)
                    drawPath(paths.bottomPath, inkColor)
                    drawPath(paths.leftPath, inkColor)
                    drawPath(paths.rightPath, inkColor)
                    if (emblemPath != null && paths.sideBandMax > 0f) {
                        withTransform({
                            translate(paths.emblemCx, paths.emblemCy)
                            rotate(pinwheelRotationDeg)
                        }) {
                            drawPath(emblemPath, color = cutoutColor, style = cutoutStroke)
                            drawPath(emblemPath, color = inkColor)
                        }
                    }
                }
            }
        }
    ) {}
}

private fun buildCleanRingPaths(
    w: Float,
    h: Float,
    yearPrefix: String,
    yearSuffix: String,
    sideWord: String,
    typeface: Typeface,
    cardWidthFrac: Float,
    cardHeightFrac: Float,
    isSquareCard: Boolean,
    ringWidthFrac: Float,
    ringHeightFrac: Float,
    centerYFrac: Float
): CachedRingPaths {
    val cx = w * 0.5f
    val cy = h * centerYFrac
    val minDim = minOf(w, h)
    val cardW = if (isSquareCard) minDim * cardWidthFrac else w * cardWidthFrac
    val cardH = if (isSquareCard) cardW else h * cardHeightFrac
    val ringW = (w * ringWidthFrac).coerceAtMost(w * 0.92f)
    val ringH = (h * ringHeightFrac).coerceAtMost(h * 0.72f)

    val cardLeft = cx - cardW * 0.5f
    val cardRight = cx + cardW * 0.5f
    val cardTop = cy - cardH * 0.5f
    val cardBottom = cy + cardH * 0.5f

    val ringLeft = cx - ringW * 0.5f
    val ringRight = cx + ringW * 0.5f
    // Clamp ringTop >= 0.145H so the top "20" arch never overlaps story progress bars / top icon buttons
    val ringTop = (cy - ringH * 0.5f).coerceAtLeast(h * 0.145f)
    val ringBottom = (cy + ringH * 0.5f).coerceAtMost(h * 0.840f)

    val gapX = (w * 0.022f).coerceAtLeast(8f)
    val gapY = (h * 0.016f).coerceAtLeast(10f)
    val leftBandW = ((cardLeft - gapX) - ringLeft).coerceAtLeast(18f)
    val rightBandW = (ringRight - (cardRight + gapX)).coerceAtLeast(18f)

    // Left & Right "RECAP" strips hug the 1:1 album cover cleanly within [cardTop..cardBottom]
    val leftPath = buildStraightWordPath(
        text = sideWord,
        typeface = typeface,
        centerX = ringLeft + leftBandW * 0.52f,
        centerY = cy,
        maxWidth = cardH * 0.98f,
        maxHeight = leftBandW * 0.96f,
        rotationDeg = -90f,
        letterSpacingEm = 0.02f
    )
    val rightPath = buildStraightWordPath(
        text = sideWord,
        typeface = typeface,
        centerX = cardRight + gapX + rightBandW * 0.48f,
        centerY = cy,
        maxWidth = cardH * 0.98f,
        maxHeight = rightBandW * 0.96f,
        rotationDeg = 90f,
        letterSpacingEm = 0.02f
    )

    // Top "20" & Bottom "26" rendered as sculpted counter-tilted arched digit lockups around the card
    val topBandH = ((cardTop - gapY) - ringTop).coerceAtLeast(28f)
    val bottomBandH = (ringBottom - (cardBottom + gapY)).coerceAtLeast(28f)
    val crownSpanW = (ringW * 0.82f).coerceAtLeast(cardW * 1.18f)

    val topPath = buildArchedPairPath(
        text = yearPrefix,
        typeface = typeface,
        centerX = cx,
        centerY = ringTop + topBandH * 0.52f,
        maxWidth = crownSpanW,
        maxHeight = topBandH * 0.86f,
        archLiftPx = topBandH * 0.14f,
        tiltDegrees = 9f,
        isTopArch = true
    )
    val bottomPath = buildArchedPairPath(
        text = yearSuffix,
        typeface = typeface,
        centerX = cx,
        centerY = cardBottom + gapY + bottomBandH * 0.48f,
        maxWidth = crownSpanW,
        maxHeight = bottomBandH * 0.86f,
        archLiftPx = bottomBandH * 0.14f,
        tiltDegrees = 8f,
        isTopArch = false
    )

    val emblemRadius = (ringW * 0.145f).coerceAtLeast(16f)
    return CachedRingPaths(
        topPath = topPath,
        bottomPath = bottomPath,
        leftPath = leftPath,
        rightPath = rightPath,
        sideBandMax = leftBandW,
        emblemCx = cx,
        emblemCy = cardBottom + gapY + bottomBandH * 0.5f,
        emblemRadius = emblemRadius
    )
}

/**
 * Scene 8 clean hollow rectangular outline frame of 4 un-warped `"RECAP"` strips
 * surrounding the 1:1 square (or portrait) PiP window.
 */
@Composable
fun MiteredOutlineRecapFrame(
    word: String = "RECAP",
    strokeColor: Color,
    strokeWidthDp: Float = 1.35f,
    cardWidthFrac: Float,
    cardHeightFrac: Float,
    isSquareCard: Boolean = true,
    centerYFrac: Float = 0.5f,
    frameWidthFrac: Float,
    frameHeightFrac: Float,
    modifier: Modifier = Modifier
) {
    val typeface = rememberRecapDisplayTypeface()

    Canvas(
        modifier = modifier.fillMaxSize().fitRecapStage9x16().drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val cx = w * 0.5f
            val cy = h * centerYFrac

            val minDim = minOf(w, h)
            val cHalfW = if (isSquareCard) minDim * cardWidthFrac * 0.5f else w * cardWidthFrac * 0.5f
            val cHalfH = if (isSquareCard) cHalfW else h * cardHeightFrac * 0.5f
            val fHalfW = w * frameWidthFrac * 0.5f
            val fHalfH = if (isSquareCard) {
                (cHalfH + (fHalfW - cHalfW)).coerceAtLeast(h * frameHeightFrac * 0.5f)
            } else {
                h * frameHeightFrac * 0.5f
            }

            val bandX = (fHalfW - cHalfW).coerceAtLeast(16f)
            val bandY = (fHalfH - cHalfH).coerceAtLeast(16f)
            val gapX = bandX * 0.16f
            val gapY = bandY * 0.16f

            val topSide = buildStraightWordPath(
                text = word,
                typeface = typeface,
                centerX = cx,
                centerY = cy - cHalfH - (bandY + gapY) * 0.5f,
                maxWidth = cHalfW * 2f * 0.96f,
                maxHeight = bandY * 0.84f,
                rotationDeg = 0f,
                letterSpacingEm = 0.03f
            )
            val bottomSide = buildStraightWordPath(
                text = word,
                typeface = typeface,
                centerX = cx,
                centerY = cy + cHalfH + (bandY + gapY) * 0.5f,
                maxWidth = cHalfW * 2f * 0.96f,
                maxHeight = bandY * 0.84f,
                rotationDeg = 180f,
                letterSpacingEm = 0.03f
            )
            val leftSide = buildStraightWordPath(
                text = word,
                typeface = typeface,
                centerX = cx - cHalfW - (bandX + gapX) * 0.5f,
                centerY = cy,
                maxWidth = cHalfH * 2f * 0.96f,
                maxHeight = bandX * 0.84f,
                rotationDeg = -90f,
                letterSpacingEm = 0.03f
            )
            val rightSide = buildStraightWordPath(
                text = word,
                typeface = typeface,
                centerX = cx + cHalfW + (bandX + gapX) * 0.5f,
                centerY = cy,
                maxWidth = cHalfH * 2f * 0.96f,
                maxHeight = bandX * 0.84f,
                rotationDeg = 90f,
                letterSpacingEm = 0.03f
            )

            val stroke = Stroke(
                width = strokeWidthDp.dp.toPx(),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round
            )

            onDrawBehind {
                drawPath(topSide, strokeColor, style = stroke)
                drawPath(rightSide, strokeColor, style = stroke)
                drawPath(bottomSide, strokeColor, style = stroke)
                drawPath(leftSide, strokeColor, style = stroke)
            }
        }
    ) {}
}

/**
 * Extracts a simplified vector path of [text] using strictly uniform 1:1 scaling
 * (zero stretching, no UV slices) and places it centered at ([centerX], [centerY]).
 */
private fun buildStraightWordPath(
    text: String,
    typeface: Typeface,
    centerX: Float,
    centerY: Float,
    maxWidth: Float,
    maxHeight: Float,
    rotationDeg: Float,
    letterSpacingEm: Float = 0.04f
): Path {
    val raw = buildTextPathRaw(text, typeface, letterSpacingEm)
    val b = RectF()
    raw.computeBounds(b, true)
    val bw = b.width().coerceAtLeast(1f)
    val bh = b.height().coerceAtLeast(1f)
    val uniformScale = minOf(maxWidth / bw, maxHeight / bh)
    val m = Matrix().apply {
        postTranslate(-b.centerX(), -b.centerY())
        postScale(uniformScale, uniformScale)
        if (rotationDeg != 0f) postRotate(rotationDeg)
        postTranslate(centerX, centerY)
    }
    raw.transform(m)
    return raw.asComposePath().apply {
        fillType = PathFillType.NonZero
    }
}

/**
 * Places short multi-character numbers ("20", "26") as rigid, un-warped individual glyphs
 * following a clean symmetrical cradle around the 1:1 card corners — sculptural and expressive
 * with zero broken curves or mesh pinch artifacts.
 */
private fun buildArchedPairPath(
    text: String,
    typeface: Typeface,
    centerX: Float,
    centerY: Float,
    maxWidth: Float,
    maxHeight: Float,
    archLiftPx: Float,
    tiltDegrees: Float,
    isTopArch: Boolean
): Path {
    if (text.length < 2) {
        return buildStraightWordPath(text, typeface, centerX, centerY, maxWidth, maxHeight, 0f)
    }
    val combined = android.graphics.Path()
    val n = text.length
    val glyphPaths = ArrayList<android.graphics.Path>(n)
    val glyphBounds = ArrayList<RectF>(n)
    var maxGlyphH = 1f
    var totalRawW = 0f
    for (i in 0 until n) {
        val gp = buildTextPathRaw(text[i].toString(), typeface, 0f)
        val gb = RectF()
        gp.computeBounds(gb, true)
        maxGlyphH = maxOf(maxGlyphH, gb.height())
        totalRawW += gb.width().coerceAtLeast(1f)
        glyphPaths.add(gp)
        glyphBounds.add(gb)
    }
    val gapFraction = 0.09f
    val rawWithGaps = totalRawW * (1f + gapFraction * (n - 1).coerceAtLeast(1) / n.toFloat())
    val uniformScale = minOf(maxWidth / rawWithGaps.coerceAtLeast(1f), maxHeight / maxGlyphH)
    val scaledWidths = glyphBounds.map { it.width().coerceAtLeast(1f) * uniformScale }
    val gapPx = (totalRawW * uniformScale) * 0.06f
    val spanW = scaledWidths.sum() + gapPx * (n - 1).coerceAtLeast(0)

    var cursorX = centerX - spanW * 0.5f
    for (i in 0 until n) {
        val tNorm = if (n == 1) 0f else (i.toFloat() / (n - 1).toFloat()) * 2f - 1f // -1 .. +1
        val sw = scaledWidths[i]
        val gx = cursorX + sw * 0.5f
        val verticalOffset = (tNorm * tNorm) * archLiftPx * (if (isTopArch) 1f else -1f)
        val angle = tNorm * tiltDegrees * (if (isTopArch) 1f else -1f)
        val gb = glyphBounds[i]
        val m = Matrix().apply {
            postTranslate(-gb.centerX(), -gb.centerY())
            postScale(uniformScale, uniformScale)
            postRotate(angle)
            postTranslate(gx, centerY + verticalOffset)
        }
        val transformed = android.graphics.Path(glyphPaths[i]).apply { transform(m) }
        combined.addPath(transformed)
        cursorX += sw + gapPx
    }
    return combined.asComposePath().apply {
        fillType = PathFillType.NonZero
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun buildMaterialEmblemPath(
    radius: Float,
    polygon: RoundedPolygon = MaterialShapes.Sunny
): Path {
    val androidPath = android.graphics.Path()
    polygon.toPath(androidPath)
    val bounds = RectF()
    androidPath.computeBounds(bounds, true)
    val maxDim = maxOf(bounds.width(), bounds.height()).coerceAtLeast(0.001f)
    val scale = (radius * 2f) / maxDim
    val matrix = Matrix().apply {
        postTranslate(-bounds.centerX(), -bounds.centerY())
        postScale(scale, scale)
    }
    androidPath.transform(matrix)
    return androidPath.asComposePath()
}

private fun simplifyGlyphPath(raw: android.graphics.Path): android.graphics.Path {
    val winding = android.graphics.Path(raw).apply {
        fillType = android.graphics.Path.FillType.WINDING
    }
    val bounds = RectF()
    winding.computeBounds(bounds, true)
    if (bounds.isEmpty) return winding
    val clip = android.graphics.Path().apply {
        addRect(
            bounds.left - 8f,
            bounds.top - 8f,
            bounds.right + 8f,
            bounds.bottom + 8f,
            android.graphics.Path.Direction.CW
        )
    }
    val simplified = android.graphics.Path()
    return if (simplified.op(winding, clip, android.graphics.Path.Op.INTERSECT) && !simplified.isEmpty) {
        simplified.apply { fillType = android.graphics.Path.FillType.WINDING }
    } else {
        winding
    }
}

private fun buildTextPathRaw(
    text: String,
    typeface: Typeface,
    letterSpacingEm: Float = 0.04f
): android.graphics.Path {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = 200f
        letterSpacing = letterSpacingEm
    }
    val p = android.graphics.Path()
    paint.getTextPath(text, 0, text.length, 0f, 0f, p)
    return simplifyGlyphPath(p)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun DrawScope.drawMaterialEmblemMark(
    centerOffset: OffsetProxy,
    radius: Float,
    fillColor: Color,
    outlineColor: Color,
    rotationDeg: Float = 0f,
    polygon: RoundedPolygon = MaterialShapes.Sunny
) {
    val p = buildMaterialEmblemPath(radius, polygon)
    withTransform({
        translate(centerOffset.x, centerOffset.y)
        rotate(rotationDeg)
    }) {
        drawPath(p, outlineColor, style = Stroke(width = radius * 0.24f, join = StrokeJoin.Round))
        drawPath(p, fillColor)
    }
}

data class OffsetProxy(val x: Float, val y: Float)
