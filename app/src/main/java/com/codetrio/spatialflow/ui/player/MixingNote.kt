package com.codetrio.spatialflow.ui.player

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.exp
import kotlin.math.min

internal val NoteTextStyle = TextStyle(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
internal val NoteColor = Color.White.copy(alpha = 0.55f)

@Composable
fun MixingNote(
    text: String = "Mixing…",
    mixing: Boolean,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = NoteTextStyle,
    baseColor: Color = NoteColor,
    glowColor: Color = Color.White
) {
    val shown by animateFloatAsState(
        targetValue = if (mixing) 1f else 0f,
        animationSpec = tween(durationMillis = if (mixing) 320 else 460),
        label = "mixingNoteAlpha"
    )
    if (shown <= 0.001f) return

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layout = remember(text, textStyle, measurer, density) {
        NoteLayout.of(text, measurer.measure(text, textStyle)) { measurer.measure(it, textStyle) }
    }
    val fontSizeSp = if (textStyle.fontSize.isSp) textStyle.fontSize.value else 11f
    val reachPx = with(density) { (fontSizeSp * 1.15f).dp.toPx().coerceAtLeast(GlowReach.toPx()) }
    val liftPx = with(density) { (fontSizeSp * 0.08f).dp.toPx().coerceAtLeast(GlowLift.toPx()) }
    val bloom = remember(density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val px = with(density) { BloomBlur.toPx() }
            if (px > 0.05f) {
                runCatching {
                    android.graphics.RenderEffect
                        .createBlurEffect(px, px, android.graphics.Shader.TileMode.DECAL)
                        .asComposeRenderEffect()
                }.getOrNull()
            } else null
        } else null
    }
    val fallbackGlows = remember(density, glowColor) {
        val blur = with(density) { 4.dp.toPx() }
        Array(GlowLevels) { Shadow(glowColor.copy(alpha = 0.75f * (it + 1) / GlowLevels), Offset.Zero, blur) }
    }

    val head = remember { Animatable(HeadStart) }
    LaunchedEffect(head) {
        while (true) {
            head.snapTo(HeadStart)
            head.animateTo(HeadEnd, tween(SweepMs, easing = SweepEasing))
            delay(RestMs)
        }
    }

    val bleed = NoteBleed
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = shown
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val blurPx = min((1f - shown) * with(density) { AppearBlur.toPx() }, MaxAppearBlurPx)
                    if (blurPx > 0.1f) {
                        renderEffect = runCatching {
                            android.graphics.RenderEffect
                                .createBlurEffect(blurPx, blurPx, android.graphics.Shader.TileMode.DECAL)
                                .asComposeRenderEffect()
                        }.getOrNull()
                    }
                }
            }
            .padding(bleed)
            .size(with(density) { layout.width.toDp() }, with(density) { layout.height.toDp() }),
    ) {
        if (bloom != null) {
            Canvas(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { renderEffect = if (head.value < HeadDark) bloom else null }
            ) {
                drawLetters(layout, head.value, reachPx, liftPx) { letter, glow ->
                    if (glow > 0.02f) drawText(letter.text, color = glowColor, alpha = BloomAlpha * glow)
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            drawLetters(layout, head.value, reachPx, liftPx) { letter, glow ->
                val shadow = if (bloom == null && glow > 0.03f) {
                    fallbackGlows[(glow * GlowLevels).toInt().coerceIn(0, GlowLevels - 1)]
                } else null
                drawText(letter.text, color = lerp(baseColor, glowColor, glow), shadow = shadow)
            }
        }
    }
}

private inline fun DrawScope.drawLetters(
    layout: NoteLayout,
    headFraction: Float,
    reach: Float,
    lift: Float,
    draw: DrawScope.(NoteLetter, Float) -> Unit
) {
    val headX = headFraction * size.width
    for (letter in layout.letters) {
        val center = letter.left + letter.text.size.width / 2f
        val distance = (center - headX) / reach
        val glow = exp(-distance * distance)
        val grow = 1f + GlowGrow * glow
        translate(left = letter.left, top = -lift * glow) {
            scale(grow, grow, pivot = Offset(letter.text.size.width / 2f, letter.text.size.height.toFloat())) {
                draw(letter, glow)
            }
        }
    }
}

private class NoteLayout(val letters: List<NoteLetter>, val width: Int, val height: Int) {
    companion object {
        fun of(text: String, whole: TextLayoutResult, measure: (String) -> TextLayoutResult): NoteLayout {
            val letters = text.indices.filter { !text[it].isWhitespace() }.map { i ->
                NoteLetter(measure(text[i].toString()), whole.getBoundingBox(i).left)
            }
            return NoteLayout(letters, whole.size.width, whole.size.height)
        }
    }
}

private class NoteLetter(val text: TextLayoutResult, val left: Float)

private const val HeadStart = -0.25f
private const val HeadEnd = 1.25f
private const val HeadDark = 1.2f
private const val SweepMs = 2_400
private val SweepEasing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)
private const val RestMs = 800L
private const val GlowLevels = 8
private const val GlowGrow = 0.05f
private const val BloomAlpha = 0.9f
private const val MaxAppearBlurPx = 12f
private val GlowReach = 13.dp
private val GlowLift = 0.8.dp
private val BloomBlur = 3.dp
private val AppearBlur = 4.dp
private val NoteBleed = 8.dp
