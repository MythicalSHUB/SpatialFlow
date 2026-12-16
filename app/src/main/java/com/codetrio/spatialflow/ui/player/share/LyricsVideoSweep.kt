package com.codetrio.spatialflow.ui.player.share

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.data.lyrics.LyricLine
import kotlin.math.abs
import kotlin.math.exp

private const val UNLIT_LYRIC_ALPHA = 0.30f
private const val ACTIVE_LINE_ZOOM = 0.025f
private const val ACTIVE_WORD_LIFT_DP = 1.5f

private const val EDGE_SOFT_CHARS = 1
private const val LATIN_LETTER_EM = 0.55f
private const val EDGE_LEAD_RATIO = 0.08f
private const val EDGE_SOFT_RATIO = 0.36f

private const val ACTIVE_LEAD_IN_SEC = 0.14
private const val ACTIVE_TAIL_OUT_SEC = 0.24
private const val NO_GAP_SEC = 0.06
private const val SPACE_TIME_WEIGHT = 0.45f

private val DEFAULT_SWEEP_BLEED: Dp = 6.dp
private val WORD_TOKEN_REGEX = Regex("\\S+")

internal fun dimmedLyricColorOf(color: Color): Color = color.copy(alpha = color.alpha * UNLIT_LYRIC_ALPHA)

@Immutable
internal data class VideoTimedSpan(
    val start: Int,
    val end: Int,
    val startSec: Double,
    val endSec: Double
)

internal data class VideoLyricLineSpec(
    val text: String,
    val line: LyricLine,
    val nextLineMs: Long?,
    val isBackground: Boolean = false
)

@Stable
internal class VideoLyricSweepLine(
    val text: String,
    val spans: List<VideoTimedSpan>
) {
    val startSec: Double = spans.firstOrNull()?.startSec ?: 0.0
    val endSec: Double = spans.lastOrNull()?.endSec ?: startSec

    val headOffset = mutableFloatStateOf(0f)
    val activeZoom = mutableFloatStateOf(0f)
    val currentPosSec = androidx.compose.runtime.mutableDoubleStateOf(0.0)

    fun reset() {
        headOffset.floatValue = 0f
        activeZoom.floatValue = 0f
        currentPosSec.doubleValue = 0.0
    }

    fun step(posSec: Double, dt: Float, snap: Boolean) {
        currentPosSec.doubleValue = posSec
        val activeForZoom = posSec in (startSec - ACTIVE_LEAD_IN_SEC)..(endSec + ACTIVE_TAIL_OUT_SEC)
        val targetZoom = if (activeForZoom) 1f else 0f
        val targetHead = computeTargetHead(posSec)

        if (snap || dt <= 0f) {
            headOffset.floatValue = targetHead
            activeZoom.floatValue = targetZoom
            return
        }

        // Lock completed lines cleanly so already-sweeped lines never bounce or re-trigger
        val curHead = headOffset.floatValue
        headOffset.floatValue = when {
            targetHead >= text.length.toFloat() && curHead >= text.length.toFloat() -> text.length.toFloat()
            abs(targetHead - curHead) < 0.05f || targetHead < curHead -> targetHead
            else -> curHead + (targetHead - curHead) * (1f - exp(-28f * dt))
        }
        approach(activeZoom, targetZoom, 7.5f, dt)
    }

    private fun computeTargetHead(posSec: Double): Float {
        if (spans.isEmpty() || text.isEmpty()) return 0f
        if (posSec <= spans.first().startSec) return 0f
        if (posSec >= spans.last().endSec) return text.length.toFloat()
        for (i in spans.indices) {
            val word = spans[i]
            if (posSec < word.startSec) return word.start.toFloat()
            if (posSec <= word.endSec) {
                val span = (word.endSec - word.startSec).coerceAtLeast(0.02)
                val within = ((posSec - word.startSec) / span).toFloat().coerceIn(0f, 1f)
                val smooth = within * within * (3f - 2f * within)
                val length = (word.end - word.start).coerceAtLeast(1)
                val following = spans.getOrNull(i + 1)
                val tail = if (following != null && following.startSec - word.endSec <= NO_GAP_SEC && following.start > word.end) {
                    following.start - word.end
                } else 0
                return if (tail > 0) {
                    val letters = length.toFloat()
                    val letterShare = letters / (letters + tail * SPACE_TIME_WEIGHT)
                    if (smooth <= letterShare) word.start + letters * (smooth / letterShare)
                    else word.end + tail * ((smooth - letterShare) / (1f - letterShare))
                } else {
                    word.start + length * smooth
                }
            }
            val following = spans.getOrNull(i + 1) ?: continue
            val gap = following.startSec - word.endSec
            if (gap > 0.0 && posSec < following.startSec) {
                val through = ((posSec - word.endSec) / gap).toFloat().coerceIn(0f, 1f)
                val smoothGap = through * through * (3f - 2f * through)
                return word.end + (following.start - word.end) * smoothGap
            }
        }
        return text.length.toFloat()
    }

    fun wordLiftFactor(spanIndex: Int): Float {
        val span = spans.getOrNull(spanIndex) ?: return 0f
        val pos = currentPosSec.doubleValue
        if (pos <= span.startSec) return 0f
        if (pos >= span.endSec) return 1f
        val raw = ((pos - span.startSec) / (span.endSec - span.startSec).coerceAtLeast(0.02)).toFloat().coerceIn(0f, 1f)
        return raw * raw * (3f - 2f * raw)
    }
}

private fun approach(
    state: MutableFloatState,
    target: Float,
    rate: Float,
    dt: Float
) {
    val cur = state.floatValue
    if (cur == target || dt <= 0f) return
    val next = cur + (target - cur) * (1f - exp(-rate * dt))
    state.floatValue = if (abs(next - target) < 0.004f) target else next
}

@Stable
internal class VideoLyricSweepState(val lines: List<VideoLyricSweepLine>)

/**
 * Drives deterministic per-frame karaoke sweep state across all video lyric lines
 * on a single `withFrameNanos` clock (compatible with both live preview and offscreen rendering).
 */
@Composable
internal fun rememberVideoLyricSweepState(
    specs: List<VideoLyricLineSpec>,
    positionMs: () -> Long
): VideoLyricSweepState {
    val state = remember(specs) {
        VideoLyricSweepState(
            specs.map { spec ->
                VideoLyricSweepLine(
                    text = spec.text,
                    spans = buildVideoTimedSpans(spec.text, spec.line, spec.nextLineMs, spec.isBackground)
                )
            }
        )
    }

    LaunchedEffect(state, positionMs) {
        var lastFrameNanos = -1L
        var lastPosSec = Double.NaN
        while (true) {
            withFrameNanos { frameNanos ->
                val posSec = positionMs() / 1000.0
                val firstFrame = lastFrameNanos < 0L
                val loopedBack = !lastPosSec.isNaN() && posSec < lastPosSec - 0.25
                val dt = if (firstFrame) 0f else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.064f)

                if (loopedBack) {
                    state.lines.forEach { it.reset() }
                }
                if (firstFrame || loopedBack || dt > 0f || posSec != lastPosSec) {
                    val snap = firstFrame || loopedBack
                    for (i in state.lines.indices) {
                        state.lines[i].step(posSec, dt, snap)
                    }
                }
                lastFrameNanos = frameNanos
                lastPosSec = posSec
            }
        }
    }
    return state
}

internal fun buildVideoTimedSpans(
    text: String,
    line: LyricLine,
    nextLineMs: Long?,
    isBackground: Boolean = false
): List<VideoTimedSpan> {
    if (text.isEmpty()) return emptyList()

    val sourceWords = if (isBackground) {
        line.backgroundWords.ifEmpty {
            line.words.filter { it.isBackground }.ifEmpty { line.words }
        }
    } else {
        line.words.filter { !it.isBackground }
    }
    val pieces = sourceWords.filter { it.text.isNotBlank() && it.durationMs > 0L }
    if (pieces.isNotEmpty()) {
        val matched = ArrayList<VideoTimedSpan>(pieces.size)
        var searchFrom = 0
        for (piece in pieces) {
            val trimmed = piece.text.trim()
            var start = text.indexOf(trimmed, searchFrom, ignoreCase = true)
            var matchedLen = trimmed.length
            if (start < 0) {
                val bare = trimmed.filterNot { it == '(' || it == ')' || it == '[' || it == ']' }.trim()
                if (bare.isNotEmpty()) {
                    start = text.indexOf(bare, searchFrom, ignoreCase = true)
                    matchedLen = bare.length
                }
            }
            if (start < 0) continue
            val end = (start + matchedLen).coerceAtMost(text.length)
            searchFrom = end
            val startSec = piece.absoluteStartTimeMs / 1000.0
            val endSec = maxOf((piece.absoluteStartTimeMs + piece.durationMs) / 1000.0, startSec + 0.05)
            matched.add(VideoTimedSpan(start, end, startSec, endSec))
        }
        if (matched.size >= (pieces.size + 1) / 2 && matched.isNotEmpty()) {
            return matched
        }
    }

    val words = WORD_TOKEN_REGEX.findAll(text).map { it.range }.toList()
    if (words.isEmpty()) return emptyList()
    val startSec = line.startTimeMs / 1000.0
    val rawEndSec = pieces.lastOrNull()?.let { (it.absoluteStartTimeMs + it.durationMs) / 1000.0 }?.takeIf { it > startSec }
        ?: nextLineMs?.let { it / 1000.0 }?.takeIf { it > startSec }
        ?: (startSec + 3.0)
    val totalDur = (rawEndSec - startSec).coerceIn(0.4, 8.0)
    val totalChars = words.sumOf { (it.last - it.first + 1).coerceAtLeast(1) }.toDouble()
    var cursorSec = startSec
    return words.map { range ->
        val weight = (range.last - range.first + 1).coerceAtLeast(1) / totalChars
        val dur = totalDur * weight
        val wStart = cursorSec
        val wEnd = (cursorSec + dur).coerceAtLeast(wStart + 0.05)
        cursorSec = wEnd
        VideoTimedSpan(range.first, (range.last + 1).coerceAtMost(text.length), wStart, wEnd)
    }
}

@Composable
internal fun VideoLyricSweepText(
    line: VideoLyricSweepLine,
    unlitText: AnnotatedString,
    litText: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    bleed: Dp = DEFAULT_SWEEP_BLEED
) {
    val textLength = litText.length
    val layoutHolder = remember(litText.text, style) { arrayOfNulls<TextLayoutResult>(1) }
    val litClipPath = remember { Path() }
    val reached by remember(line) { derivedStateOf { line.headOffset.floatValue > 0f } }
    val pivotX = when (style.textAlign) {
        TextAlign.Center -> 0.5f
        TextAlign.End, TextAlign.Right -> 1f
        else -> 0f
    }

    Box(
        modifier = modifier.graphicsLayer {
            val z = line.activeZoom.floatValue
            if (z > 0.001f) {
                val s = 1f + ACTIVE_LINE_ZOOM * z
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(pivotX, 0.5f)
            }
        }
    ) {
        BasicText(
            text = unlitText,
            style = style,
            overflow = TextOverflow.Clip,
            onTextLayout = { layoutHolder[0] = it },
            modifier = Modifier.drawWithContent {
                val layout = layoutHolder[0]
                if (layout == null || line.spans.isEmpty() || line.activeZoom.floatValue <= 0.001f) {
                    drawContent()
                    return@drawWithContent
                }
                val maxLiftPx = ACTIVE_WORD_LIFT_DP.dp.toPx() * line.activeZoom.floatValue
                drawLiftedLineWords(layout, line, maxLiftPx, bleed.toPx()) {
                    this@drawWithContent.drawContent()
                }
            }
        )

        if (reached) {
            BasicText(
                text = litText,
                style = style,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .graphicsLayer {
                        compositingStrategy = if (line.headOffset.floatValue < textLength) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .drawWithContent {
                        val layout = layoutHolder[0] ?: return@drawWithContent
                        val h = line.headOffset.floatValue
                        if (h <= 0f || textLength == 0) return@drawWithContent
                        val maxLiftPx = ACTIVE_WORD_LIFT_DP.dp.toPx() * line.activeZoom.floatValue
                        if (h >= textLength.toFloat()) {
                            if (line.spans.isNotEmpty() && maxLiftPx > 0.01f) {
                                drawLiftedLineWords(layout, line, maxLiftPx, bleed.toPx()) {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                drawContent()
                            }
                            return@drawWithContent
                        }

                        val reach = bleed.toPx()
                        val lastLine = layout.lineCount - 1
                        fun topOf(l: Int) = layout.getLineTop(l) - if (l == 0) reach else 0f
                        fun bottomOf(l: Int) = layout.getLineBottom(l) + if (l == lastLine) reach else 0f

                        val headOffset = h.toInt().coerceIn(0, textLength)
                        val headLine = layout.getLineForOffset(headOffset.coerceAtMost(textLength - 1))
                        val rtl = layout.getParagraphDirection(headLine) == ResolvedTextDirection.Rtl
                        val flow = if (rtl) -1f else 1f

                        val baseOffset = headOffset.coerceAtMost(textLength - 1)
                        val frac = (h - headOffset).coerceIn(0f, 1f)
                        val x0 = layout.getHorizontalPosition(baseOffset, true)
                        val x1 = if (baseOffset + 1 <= layout.getLineEnd(headLine, true)) {
                            layout.getHorizontalPosition((baseOffset + 1).coerceAtMost(textLength), true)
                        } else x0
                        val headX = x0 + (x1 - x0) * frac

                        val lineTop = topOf(headLine)
                        val lineBottom = bottomOf(headLine)
                        val lineHeightPx = (layout.getLineBottom(headLine) - layout.getLineTop(headLine)).coerceAtLeast(1f)

                        val softFrom = layout.getHorizontalPosition(
                            (headOffset - EDGE_SOFT_CHARS).coerceAtLeast(layout.getLineStart(headLine)),
                            true
                        )
                        val softMax = lineHeightPx * LATIN_LETTER_EM
                        val edgeSoftPx = lineHeightPx * EDGE_SOFT_RATIO
                        val edgeLeadPx = lineHeightPx * EDGE_LEAD_RATIO
                        val fromX = if ((headX - softFrom) * flow > 0f) {
                            headX - flow * minOf((headX - softFrom) * flow, softMax)
                        } else {
                            headX - edgeSoftPx * flow
                        }
                        val toX = headX + edgeLeadPx * flow

                        litClipPath.rewind()
                        for (l in 0..headLine) {
                            var left = layout.getLineLeft(l) - reach
                            var right = layout.getLineRight(l) + reach
                            if (l == headLine && headOffset < textLength) {
                                if (rtl) left = maxOf(toX, left) else right = minOf(toX, right)
                            }
                            if (right > left) {
                                litClipPath.addRect(Rect(left, topOf(l), right, bottomOf(l)))
                            }
                        }

                        clipPath(litClipPath) {
                            if (line.spans.isNotEmpty() && maxLiftPx > 0.01f) {
                                drawLiftedLineWords(layout, line, maxLiftPx, reach) {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                this@drawWithContent.drawContent()
                            }
                        }

                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Black,
                                1f to Color.Transparent,
                                startX = fromX,
                                endX = toX
                            ),
                            topLeft = Offset(minOf(fromX, toX), lineTop),
                            size = Size(abs(toX - fromX).coerceAtLeast(1f), (lineBottom - lineTop).coerceAtLeast(1f)),
                            blendMode = BlendMode.DstIn
                        )
                    }
            )
        }
    }
}

/**
 * Draws the shaped single-TextLayoutResult in per-word horizontal bands with smooth upward lift,
 * preserving multi-language shaping (Devanagari, Arabic, CJK, emoji) while lifting only active/sung words.
 * Uses zero-allocation `clipRect` instead of allocating `Path` or `Triple` objects per frame.
 */
private inline fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiftedLineWords(
    layout: TextLayoutResult,
    line: VideoLyricSweepLine,
    maxLiftPx: Float,
    bleedPx: Float,
    drawContentBlock: () -> Unit
) {
    val lineCount = layout.lineCount
    val spans = line.spans
    for (l in 0 until lineCount) {
        val lineStart = layout.getLineStart(l)
        val lineEnd = layout.getLineEnd(l, true)
        val lineTop = layout.getLineTop(l) - if (l == 0) bleedPx else 0f
        val lineBottom = layout.getLineBottom(l) + if (l == lineCount - 1) bleedPx else 0f
        val rtl = layout.getParagraphDirection(l) == ResolvedTextDirection.Rtl
        val lineLeft = layout.getLineLeft(l) - bleedPx
        val lineRight = layout.getLineRight(l) + bleedPx

        // Find contiguous span range for this visual line without allocating lists
        var firstSpan = -1
        var lastSpan = -1
        for (i in spans.indices) {
            val s = spans[i]
            if (s.end > lineStart && s.start < lineEnd) {
                if (firstSpan < 0) firstSpan = i
                lastSpan = i
            }
        }
        if (firstSpan < 0) {
            clipRect(lineLeft, lineTop, lineRight, lineBottom) {
                drawContentBlock()
            }
            continue
        }

        if (!rtl) {
            var cursorX = lineLeft
            for (i in firstSpan..lastSpan) {
                val s = spans[i]
                val clampedStart = s.start.coerceIn(lineStart, lineEnd)
                val clampedEnd = s.end.coerceIn(lineStart, lineEnd)
                val wRight = maxOf(
                    layout.getHorizontalPosition(clampedStart, true),
                    layout.getHorizontalPosition(clampedEnd, false)
                )
                val bandRight = if (i < lastSpan) {
                    val next = spans[i + 1]
                    val nextLeft = minOf(
                        layout.getHorizontalPosition(next.start.coerceIn(lineStart, lineEnd), true),
                        layout.getHorizontalPosition(next.end.coerceIn(lineStart, lineEnd), false)
                    )
                    (wRight + nextLeft) * 0.5f
                } else {
                    lineRight
                }
                val clampedLeft = cursorX.coerceAtLeast(lineLeft)
                val clampedRight = bandRight.coerceAtMost(lineRight)
                if (clampedRight > clampedLeft) {
                    val dy = -maxLiftPx * line.wordLiftFactor(i)
                    clipRect(clampedLeft, lineTop - maxLiftPx - 2f, clampedRight, lineBottom + 2f) {
                        drawContext.transform.translate(top = dy)
                        drawContentBlock()
                        drawContext.transform.translate(top = -dy)
                    }
                }
                cursorX = clampedRight
            }
        } else {
            // RTL visual order runs right-to-left (spans ordered logically)
            var cursorX = lineRight
            for (i in firstSpan..lastSpan) {
                val s = spans[i]
                val clampedStart = s.start.coerceIn(lineStart, lineEnd)
                val clampedEnd = s.end.coerceIn(lineStart, lineEnd)
                val wLeft = minOf(
                    layout.getHorizontalPosition(clampedStart, true),
                    layout.getHorizontalPosition(clampedEnd, false)
                )
                val bandLeft = if (i < lastSpan) {
                    val next = spans[i + 1]
                    val nextRight = maxOf(
                        layout.getHorizontalPosition(next.start.coerceIn(lineStart, lineEnd), true),
                        layout.getHorizontalPosition(next.end.coerceIn(lineStart, lineEnd), false)
                    )
                    (wLeft + nextRight) * 0.5f
                } else {
                    lineLeft
                }
                val clampedRight = cursorX.coerceAtMost(lineRight)
                val clampedLeft = bandLeft.coerceAtLeast(lineLeft)
                if (clampedRight > clampedLeft) {
                    val dy = -maxLiftPx * line.wordLiftFactor(i)
                    clipRect(clampedLeft, lineTop - maxLiftPx - 2f, clampedRight, lineBottom + 2f) {
                        drawContext.transform.translate(top = dy)
                        drawContentBlock()
                        drawContext.transform.translate(top = -dy)
                    }
                }
                cursorX = clampedLeft
            }
        }
    }
}
