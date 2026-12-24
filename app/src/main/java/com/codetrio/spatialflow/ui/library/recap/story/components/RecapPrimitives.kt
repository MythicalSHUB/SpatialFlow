package com.codetrio.spatialflow.ui.library.recap.story.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.codetrio.spatialflow.ui.library.recap.story.motion.RecapMotion
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapDisplayWideFont
import com.codetrio.spatialflow.ui.library.recap.story.theme.RecapHeadlineFont
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Giant staggered tone-on-tone "26" wallpaper drifting behind Scenes 5, 6, 7, 9, and 12.
 * Pre-renders the glyph once into a `0.35×` `ImageBitmap` inside `drawWithCache`
 * (zero per-frame giant vector glyph tessellation).
 */
@Composable
fun TiledGlyphBackdrop(
    glyph: String = "26",
    glyphColor: Color,
    driftProgress: () -> Float = { 0f },
    scaleMultiplier: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val typeface = rememberRecapDisplayTypeface()

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val texScale = 0.35f
                val fullTextSize = w * 0.88f * scaleMultiplier
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    this.typeface = typeface
                    color = glyphColor.toArgb()
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = fullTextSize * texScale
                }
                val fm = paint.fontMetrics
                val bmpW = (paint.measureText(glyph) + fullTextSize * texScale * 0.14f)
                    .roundToInt()
                    .coerceAtLeast(8)
                val bmpH = (fm.descent - fm.ascent).roundToInt().coerceAtLeast(8)
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(bmp).drawText(glyph, bmpW * 0.5f, -fm.ascent, paint)
                val img = bmp.asImageBitmap()
                val drawW = (bmpW / texScale).roundToInt()
                val drawH = (bmpH / texScale).roundToInt()
                val rowStep = h * 0.44f

                onDrawBehind {
                    val d = driftProgress()
                    val shiftY = (d * rowStep * 0.18f) % rowStep
                    for (r in -1..3) {
                        val centerY = r * rowStep + h * 0.16f + shiftY
                        val shiftX = if (r % 2 == 0) w * 0.04f else -w * 0.14f
                        val dstX = (w * 0.5f + shiftX - drawW * 0.5f).roundToInt()
                        val dstY = (centerY - drawH * 0.5f).roundToInt()
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(dstX, dstY),
                            dstSize = IntSize(drawW, drawH)
                        )
                    }
                }
            }
    )
}

/**
 * Subtle rotating Material 3 Expressive polygon watermark accent (zero extra `Canvas` node;
 * attaches `drawWithCache` directly to a lightweight `Box`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MaterialShapeBgAccent(
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    color: Color,
    cxFrac: Float = 0.5f,
    cyFrac: Float = 0.5f,
    radiusFrac: Float = 0.46f,
    rotationDeg: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .drawWithCache {
                val r = minOf(size.width, size.height) * radiusFrac
                val path = buildMaterialEmblemPath(r, polygon)
                val px = size.width * cxFrac
                val py = size.height * cyFrac
                onDrawBehind {
                    withTransform({
                        translate(px, py)
                        rotate(rotationDeg())
                    }) {
                        drawPath(path, color = color)
                    }
                }
            }
    )
}

/**
 * Tumbling typography overlay (retained for preview/test compatibility).
 */
@Composable
fun TumbleTypographyOverlay(
    yearPrefix: String = "20",
    yearSuffix: String = "26",
    word: String = "RECAP",
    tint: Color,
    timeMs: () -> Long,
    modifier: Modifier = Modifier
) {
    val tokens = remember(yearPrefix, yearSuffix, word) {
        listOf(
            TumbleToken(yearPrefix, -0.35f, -0.30f, 0.50f, 0.14f, -42f, -4f, 0.46f, 1.55f),
            TumbleToken(word, -0.55f, 0.35f, 0.08f, 0.48f, -125f, -90f, 0.28f, 1.45f),
            TumbleToken(word, 1.55f, 0.62f, 0.92f, 0.48f, 130f, 90f, 0.28f, 1.45f),
            TumbleToken(word, 0.48f, 0.18f, 0.34f, 0.27f, -26f, -10f, 0.11f, 1.85f),
            TumbleToken(yearPrefix, 0.65f, 0.08f, 0.42f, 0.36f, 48f, 12f, 0.16f, 1.75f),
            TumbleToken(yearSuffix, 0.55f, 1.38f, 0.50f, 0.91f, 38f, 3f, 0.46f, 1.60f),
            TumbleToken(word, 0.25f, 1.25f, 0.46f, 0.67f, 198f, 180f, 0.12f, 1.6f)
        )
    }
    val typeface = rememberRecapDisplayTypeface()
    val paint = remember(typeface) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        val t = timeMs()
        val w = size.width
        val h = size.height
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            tokens.forEachIndexed { idx, tok ->
                val delay = idx * RecapMotion.TUMBLE_GLYPH_STAGGER_MS
                val p = RecapMotion.easedSegment(
                    timeMs = t,
                    startMs = delay,
                    endMs = RecapMotion.TUMBLE_SETTLE_MS + delay,
                    easing = RecapMotion.HeadingSlideEasing
                )
                val x = RecapMotion.lerp(tok.startX, tok.endX, p) * w
                val y = RecapMotion.lerp(tok.startY, tok.endY, p) * h
                val rot = RecapMotion.lerp(tok.startRot, tok.endRot, p)
                val sc = RecapMotion.lerp(tok.startScale, 1f, p)

                paint.color = tint.copy(alpha = (0.88f * (0.35f + 0.65f * p)).coerceIn(0f, 1f)).toArgb()
                paint.textSize = w * tok.sizeFrac
                val fm = paint.fontMetrics
                val centerY = -(fm.ascent + fm.descent) * 0.5f

                nc.save()
                nc.translate(x, y)
                nc.rotate(rot)
                nc.scale(sc, sc)
                nc.drawText(tok.text, 0f, centerY, paint)
                nc.restore()
            }
        }
    }
}

private data class TumbleToken(
    val text: String,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val startRot: Float,
    val endRot: Float,
    val sizeFrac: Float,
    val startScale: Float
)

private val PAREN_TAG_REGEX = Regex(
    """\s*[\(\[]\s*(?:feat\.?|ft\.?|featuring|from\b|with\b|official\b|lyric(?:s)?\b|music\s+video|audio|visualizer|remaster(?:ed)?\b|deluxe\b|radio\s+edit|single\s+version|bonus\s+track|live\s+at\b|acoustic\b|sped\s+up|slowed|instrumental|ost\b|soundtrack|motion\s+picture).*?[\)\]]""",
    RegexOption.IGNORE_CASE
)
private val TRAILING_FEAT_REGEX = Regex(
    """\s+(?:[-–—]\s*)?(?:feat\.?|ft\.?|featuring)\s+.*$""",
    RegexOption.IGNORE_CASE
)
private val TRAILING_PIPE_REGEX = Regex("""\s*\|.*$""")
private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

/**
 * Strips extra title metadata tags (such as `(feat. …)`, `(From "…")`, `[Official Video]`,
 * trailing `| …`) BEFORE auto-sizing so long song/album names stay large on one line.
 */
fun cleanDisplayTitle(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val stripped = trimmed
        .replace(PAREN_TAG_REGEX, "")
        .replace(TRAILING_PIPE_REGEX, "")
        .replace(TRAILING_FEAT_REGEX, "")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim(' ', '-', '–', '—', '|', '·', '•')
    return stripped.ifBlank { trimmed }
}

/**
 * Strict single-line auto-sizing text component used across every Recap slide:
 * zero wrapping, zero "..." ellipsis truncation, and optional metadata-tag stripping first.
 */
@Composable
fun SingleLineFitText(
    text: String,
    style: TextStyle,
    maxFontSize: TextUnit,
    minFontSize: TextUnit = 11.sp,
    modifier: Modifier = Modifier,
    stripTitleTags: Boolean = false
) {
    val displayText = if (stripTitleTags) {
        remember(text) { cleanDisplayTitle(text) }
    } else {
        text
    }
    val safeMin = if (minFontSize.value > maxFontSize.value) maxFontSize else minFontSize
    BasicText(
        text = displayText,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        autoSize = TextAutoSize.StepBased(
            minFontSize = safeMin,
            maxFontSize = maxFontSize,
            stepSize = 1.sp
        ),
        style = style.copy(lineHeight = 1.08.em),
        modifier = modifier
    )
}

@Composable
fun SlideFromRightHeadline(
    text: String,
    color: Color,
    fontSize: TextUnit,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    startScale: Float = 1.65f,
    startOffsetFrac: Float = 0.85f,
    textAlign: TextAlign = TextAlign.Center,
    fontWeight: FontWeight = FontWeight.Black,
    minFontSize: TextUnit = 18.sp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = RecapMotion.HeadingSlideEasing.transform(progress().coerceIn(0f, 1f))
                translationX = (1f - p) * size.width * startOffsetFrac
                val s = RecapMotion.lerp(startScale, 1f, p)
                scaleX = s
                scaleY = s
                alpha = (p * 2.2f).coerceIn(0f, 1f)
            },
        contentAlignment = Alignment.Center
    ) {
        SingleLineFitText(
            text = text,
            maxFontSize = fontSize,
            minFontSize = minFontSize,
            style = TextStyle(
                color = color,
                fontFamily = RecapHeadlineFont,
                fontWeight = fontWeight,
                fontSize = fontSize,
                letterSpacing = (-0.8).sp,
                textAlign = textAlign
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun GradientDisplayText(
    text: String,
    topColor: Color,
    bottomColor: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit = fontSize * 1.06f,
    useWideFont: Boolean = false,
    alpha: Float = 1f,
    minFontSize: TextUnit = 16.sp,
    stripTitleTags: Boolean = false,
    modifier: Modifier = Modifier
) {
    val brush = remember(topColor, bottomColor, alpha) {
        Brush.verticalGradient(
            listOf(topColor.copy(alpha = alpha), bottomColor.copy(alpha = alpha))
        )
    }
    SingleLineFitText(
        text = text,
        maxFontSize = fontSize,
        minFontSize = minFontSize,
        stripTitleTags = stripTitleTags,
        style = TextStyle(
            brush = brush,
            fontFamily = if (useWideFont) RecapDisplayWideFont else RecapHeadlineFont,
            fontWeight = FontWeight.Black,
            fontSize = fontSize,
            letterSpacing = if (useWideFont) (-0.5).sp else (-0.4).sp,
            textAlign = TextAlign.Center
        ),
        modifier = modifier
    )
}

@Composable
fun GradientMarqueeStrip(
    text: String,
    topColor: Color,
    bottomColor: Color,
    fontSize: TextUnit,
    scrollDirection: Float = -1f,
    speedPxPerSec: Float = 175f,
    elapsedSeconds: () -> Float,
    modifier: Modifier = Modifier
) {
    val typeface = rememberRecapDisplayTypeface()
    val unitText = remember(text) { "$text   " }

    Canvas(
        modifier = modifier
            .clipToBounds()
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)
                val pxSize = fontSize.toPx()
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    this.typeface = typeface
                    textSize = pxSize
                    shader = android.graphics.LinearGradient(
                        0f, 0f, 0f, h,
                        topColor.toArgb(), bottomColor.toArgb(),
                        android.graphics.Shader.TileMode.CLAMP
                    )
                }
                val unitWidth = paint.measureText(unitText).coerceAtLeast(1f)
                val fm = paint.fontMetrics
                val baseline = (h - fm.ascent - fm.descent) * 0.5f

                onDrawBehind {
                    val offsetRaw = (elapsedSeconds() * speedPxPerSec * scrollDirection) % unitWidth
                    val startX = if (offsetRaw > 0f) offsetRaw - unitWidth else offsetRaw
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        var x = startX
                        while (x < w + unitWidth) {
                            nc.drawText(unitText, x, baseline, paint)
                            x += unitWidth
                        }
                    }
                }
            }
    ) {}
}

fun Modifier.fractionalBounds(
    cxFrac: Float,
    cyFrac: Float,
    wFrac: Float,
    hFrac: Float
): Modifier = this.layout { measurable, constraints ->
    val parentW = constraints.maxWidth
    val parentH = constraints.maxHeight
    val childW = (parentW * wFrac).toInt().coerceAtLeast(1)
    val childH = (parentH * hFrac).toInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(childW, childH))
    layout(parentW, parentH) {
        val x = (parentW * cxFrac - childW * 0.5f).toInt()
        val y = (parentH * cyFrac - childH * 0.5f).toInt()
        placeable.place(x, y)
    }
}

/**
 * Forces a true 1:1 square layout (`side x side`) using [sizeFrac] of the stage's smaller
 * dimension (typically width in 9:16 portrait), guaranteeing pixel-square album art covers.
 */
fun Modifier.squareBounds(
    cxFrac: Float,
    cyFrac: Float,
    sizeFrac: Float
): Modifier = this.layout { measurable, constraints ->
    val parentW = constraints.maxWidth
    val parentH = constraints.maxHeight
    val side = (minOf(parentW, parentH) * sizeFrac).toInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(parentW, parentH) {
        val x = (parentW * cxFrac - side * 0.5f).toInt()
        val y = (parentH * cyFrac - side * 0.5f).toInt()
        placeable.place(x, y)
    }
}

fun dissolveThresholdFor(index: Int, total: Int): Float {
    val angleSeed = sin(index * 12.9898f) * 43758.5453f
    val frac = angleSeed - kotlin.math.floor(angleSeed)
    return ((index.toFloat() / total.coerceAtLeast(1)) * 0.45f + frac * 0.55f).coerceIn(0f, 0.96f)
}

fun parallaxOffset(timeMs: Long, phase: Float, amplitudePx: Float): Float {
    return (cos(timeMs / 2400.0 + phase) * amplitudePx).toFloat()
}
