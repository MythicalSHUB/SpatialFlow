package com.codetrio.spatialflow.ui.player.lyrics

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricWord
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single source of truth for spatial/motion constants shared by native `KaraokeLyricsView`,
 * Share preview (`LyricsVideoCard`), and MP4 export (`LyricsVideoExporter`).
 */
internal object LyricsMotionSpec {
    const val SCROLL_DURATION_MS = 780L
    val ScrollEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    const val TRANSITION_DURATION_MS = 600L
    val TransitionEasing = FastOutSlowInEasing

    const val ANCHOR_OFFSET_FRACTION = 0.055f
    const val ANCHOR_OFFSET_MIN_DP = 72f

    const val STAGGER_LAG_PER_ROW_MS = 95f
    const val STAGGER_MAX_ROWS = 9

    const val ALPHA_ACTIVE = 1.0f
    const val ALPHA_PAST = 0.24f
    const val ALPHA_FUTURE_D1 = 0.50f
    const val ALPHA_FUTURE_D2 = 0.42f
    const val ALPHA_FUTURE_OTHER = 0.38f

    const val SCALE_ACTIVE = 1.06f
    const val SCALE_PAST = 0.93f
    const val SCALE_FUTURE = 0.98f

    const val BLUR_ACTIVE_DP = 0f
    const val BLUR_D1_DP = 0.8f
    const val BLUR_D2_DP = 2.0f
    const val BLUR_OTHER_DP = 3.5f

    const val MAIN_FONT_SP = 32f
    const val MAIN_LINE_HEIGHT_SP = 40f
    const val MAIN_LETTER_SPACING_SP = -0.5f

    const val BG_FONT_SP = 26f
    const val BG_LINE_HEIGHT_SP = 34f
    const val BG_LETTER_SPACING_SP = -0.2f

    const val LINE_PAD_START_DP = 20f
    const val LINE_PAD_END_DP = 28f
    const val LINE_PAD_VERT_DP = 14f

    const val SPACER_ADJACENT_DP = 8f
    const val SPACER_OTHER_DP = 6f

    const val MAIN_DIM_ALPHA = 0.45f
    const val BG_LIT_ALPHA = 0.75f
    const val BG_DIM_ALPHA = 0.30f

    const val BG_LEAD_IN_MS = 400L
    const val BG_TAIL_OUT_MS = 400L
    const val BG_ACTIVE_LEAD_MS = 150L
    const val BG_ACTIVE_TAIL_MS = 200L
    const val BG_ENTER_MS = 260L
    const val BG_EXIT_MS = 200L

    fun targetAlpha(isVisuallyActive: Boolean, isPast: Boolean, distance: Int): Float = when {
        isVisuallyActive -> ALPHA_ACTIVE
        isPast -> ALPHA_PAST
        distance == 1 -> ALPHA_FUTURE_D1
        distance == 2 -> ALPHA_FUTURE_D2
        else -> ALPHA_FUTURE_OTHER
    }

    fun targetScale(isVisuallyActive: Boolean, isPast: Boolean): Float = when {
        isVisuallyActive -> SCALE_ACTIVE
        isPast -> SCALE_PAST
        else -> SCALE_FUTURE
    }

    fun targetBlurDp(isVisuallyActive: Boolean, distance: Int): Float = when {
        isVisuallyActive -> BLUR_ACTIVE_DP
        distance == 1 -> BLUR_D1_DP
        distance == 2 -> BLUR_D2_DP
        else -> BLUR_OTHER_DP
    }
}

internal data class KaraokeTimedSpan(
    val startMs: Long,
    val endMs: Long,
    val startChar: Int,
    val endChar: Int,
)

internal data class VisualWord(
    val text: String,
    val startTimeMs: Long,
    val durationMs: Long,
    val isTimed: Boolean,
)

private const val STAGGER_SUBSTEP_MS = 1000f / 60f

internal val LYRICS_BRACKET_REGEX =
    Regex("""^(.+?)\s*((\([^\)]+\)\s*|\[[^\]]+\]\s*|\{[^\}]+\}\s*)+)$""")
internal val LYRICS_WHITESPACE_REGEX = Regex("[ \\t]+")

private val GROUP_AGENT_TOKENS = setOf("v1000", "all", "group", "both", "chorus", "everyone", "ensemble")
private val SINGER_1_TOKENS = setOf("v1", "singer1", "artist1", "primary")
private val SINGER_2_TOKENS = setOf("v2", "singer2", "artist2", "secondary")
private val SINGER_3_TOKENS = setOf("v3", "singer3", "artist3", "tertiary")
private val PREFIX_SINGER_2 = listOf("[singer 2", "[artist 2", "(singer 2", "(artist 2", "[duet 2")
private val PREFIX_SINGER_3 = listOf("[singer 3", "[artist 3", "(singer 3", "(artist 3", "[duet 3")
private val PREFIX_GROUP = listOf("[all", "[both", "[group", "[chorus", "(all", "(both")

/**
 * Automatic singer-based alignment shared by native `KaraokeLyricsView`, Share preview, MP4 export,
 * and image cards:
 * - Group/all vocals (including Apple TTML `v1000`) always resolve to [TextAlign.Center] and
 *   **never** steal solo singer 1/2 slots even when appearing before singer 2.
 * - 1st solo singer -> [TextAlign.Start]
 * - 2nd solo singer -> [TextAlign.End]
 * - 3rd solo singer -> [TextAlign.Center]
 * - Additional solo singers -> alternate [TextAlign.Start] / [TextAlign.End]
 * - RTL lines -> [TextAlign.End] unless explicitly group/center.
 */
internal fun resolveSingerAlignments(lines: List<LyricLine>): List<TextAlign> {
    if (lines.isEmpty()) return emptyList()

    // First pass: discover non-group solo singers in order while respecting explicit v1/v2/v3 tags.
    val assignedSolo = LinkedHashMap<String, TextAlign>()
    val seenUnassigned = ArrayList<String>()

    fun classifyRawAgent(raw: String): String {
        val norm = raw.trim().lowercase()
        return when {
            norm in GROUP_AGENT_TOKENS || norm.contains("group") || norm.contains("chorus") -> "group"
            norm in SINGER_1_TOKENS || norm.endsWith("singer1") || norm.endsWith("artist1") -> "v1"
            norm in SINGER_2_TOKENS || norm.contains("v2") || norm.contains("singer2") || norm.contains("artist2") || norm.contains("secondary") -> "v2"
            norm in SINGER_3_TOKENS || norm.contains("v3") || norm.contains("singer3") || norm.contains("artist3") || norm.contains("tertiary") -> "v3"
            else -> norm
        }
    }

    for (line in lines) {
        if (line.isInterlude) continue
        val agentRaw = line.agent?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val key = classifyRawAgent(agentRaw)
        when (key) {
            "group" -> Unit
            "v1" -> assignedSolo.putIfAbsent(key, TextAlign.Start)
            "v2" -> assignedSolo.putIfAbsent(key, TextAlign.End)
            "v3" -> assignedSolo.putIfAbsent(key, TextAlign.Center)
            else -> if (key !in assignedSolo && key !in seenUnassigned) {
                seenUnassigned.add(key)
            }
        }
    }

    // Fill any custom non-vN agent identifiers into free solo slots in order of appearance
    val usedSlots = assignedSolo.values.toMutableSet()
    val preferredOrder = listOf(TextAlign.Start, TextAlign.End, TextAlign.Center)
    var overflowIdx = 0
    for (custom in seenUnassigned) {
        val free = preferredOrder.firstOrNull { it !in usedSlots }
        val slot = if (free != null) {
            usedSlots.add(free)
            free
        } else {
            val alt = if (overflowIdx % 2 == 0) TextAlign.Start else TextAlign.End
            overflowIdx++
            alt
        }
        assignedSolo[custom] = slot
    }

    return lines.map { line ->
        val agentRaw = line.agent?.trim()?.takeIf { it.isNotEmpty() }
        val trimmedLower = line.content.trim().lowercase()
        val align = when {
            agentRaw != null -> {
                val key = classifyRawAgent(agentRaw)
                if (key == "group") TextAlign.Center else (assignedSolo[key] ?: TextAlign.Start)
            }
            PREFIX_GROUP.any { trimmedLower.startsWith(it) } -> TextAlign.Center
            PREFIX_SINGER_3.any { trimmedLower.startsWith(it) } -> TextAlign.Center
            line.isRightAligned || PREFIX_SINGER_2.any { trimmedLower.startsWith(it) } -> TextAlign.End
            else -> TextAlign.Start
        }
        if (align == TextAlign.Start && isRtlText(line.content)) TextAlign.End else align
    }
}

internal fun isRtlText(text: String): Boolean {
    for (ch in text) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE,
            -> return true

            Character.DIRECTIONALITY_LEFT_TO_RIGHT,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE,
            -> return false
        }
    }
    return false
}

internal fun getLineSweepEndTimeMs(line: LyricLine, fallbackNextStartMs: Long): Long {
    val mainWordEnd = if (line.words.isNotEmpty()) {
        line.words.filter { !it.isBackground }
            .maxOfOrNull { it.absoluteStartTimeMs + it.durationMs } ?: 0L
    } else 0L

    val bgWordEnd = if (line.backgroundWords.isNotEmpty()) {
        line.backgroundWords.maxOfOrNull { it.absoluteStartTimeMs + it.durationMs } ?: 0L
    } else if (line.words.any { it.isBackground }) {
        line.words.filter { it.isBackground }
            .maxOfOrNull { it.absoluteStartTimeMs + it.durationMs } ?: 0L
    } else if (line.words.isNotEmpty()) {
        line.words.maxOfOrNull { it.absoluteStartTimeMs + it.durationMs } ?: 0L
    } else if (line.backgroundContent != null) {
        line.startTimeMs + 3500L
    } else 0L

    val maxWordEnd = maxOf(mainWordEnd, bgWordEnd)
    return if (maxWordEnd > line.startTimeMs) maxWordEnd else fallbackNextStartMs
}

internal fun mergeBackgroundVocalLines(lines: List<LyricLine>): List<LyricLine> {
    if (lines.isEmpty()) return lines
    val result = mutableListOf<LyricLine>()
    for (line in lines) {
        val prev = result.lastOrNull()
        val isBracketOnly = line.content.trim().let { it.startsWith("(") && it.endsWith(")") }
        val isBg = line.isBackground || isBracketOnly

        if (isBg && prev != null && !prev.isInterlude && prev.backgroundContent == null) {
            val prevEnd = getLineSweepEndTimeMs(prev, prev.startTimeMs + 4000L)
            if (line.startTimeMs <= prevEnd + 2500L && line.startTimeMs >= prev.startTimeMs - 500L) {
                val bgWords = if (line.words.isNotEmpty()) {
                    line.words.map { it.copy(isBackground = true) }
                } else {
                    val bgDur = (prevEnd - line.startTimeMs).coerceAtLeast(2000L)
                    listOf(
                        LyricWord(
                            text = line.content,
                            absoluteStartTimeMs = line.startTimeMs,
                            durationMs = bgDur,
                            isBackground = true,
                        )
                    )
                }
                result[result.lastIndex] = prev.copy(
                    backgroundContent = line.content,
                    backgroundWords = bgWords,
                )
                continue
            }
        }
        result.add(line)
    }
    return result
}

internal fun computeActiveLineIndex(posMs: Long, displayLyrics: List<LyricLine>): Int {
    if (displayLyrics.isEmpty()) return -1
    var candidate = -1
    for (i in displayLyrics.indices) {
        val line = displayLyrics[i]
        if (line.isInterlude) continue
        if (line.startTimeMs <= posMs) {
            candidate = i
        } else break
    }
    while (candidate > 0 && displayLyrics[candidate].isBackground) {
        candidate--
    }
    if (candidate > 0) {
        var prevMainIdx = candidate - 1
        while (prevMainIdx > 0 && (displayLyrics[prevMainIdx].isInterlude || displayLyrics[prevMainIdx].isBackground)) {
            prevMainIdx--
        }
        if (prevMainIdx >= 0) {
            val prevLine = displayLyrics[prevMainIdx]
            val nextStart = displayLyrics[candidate].startTimeMs
            val prevSweepEnd = getLineSweepEndTimeMs(prevLine, nextStart)
            if (posMs < prevSweepEnd) {
                candidate = prevMainIdx
            }
        }
    }
    return candidate
}

/**
 * Splits a [LyricLine] into main content + background vocal layer + timing bounds using the exact
 * native `KaraokeLyricsView` rules.
 */
internal data class ParsedLyricLineParts(
    val mainContent: String,
    val bracketContent: String?,
    val mainTimingWords: List<LyricWord>,
    val bracketTimingWords: List<LyricWord>,
    val bgStartMs: Long,
    val bgEndMs: Long,
    val isStandaloneBackground: Boolean,
)

internal fun parseLyricLineParts(
    line: LyricLine,
    lineStartMs: Long,
    lineEndMs: Long,
): ParsedLyricLineParts {
    val isKaraoke = line.isWordByWord && line.words.isNotEmpty()
    val bracketMatch = if (line.backgroundContent != null || line.isBackground) {
        null
    } else {
        LYRICS_BRACKET_REGEX.find(line.content.trim())
    }
    val hasValidMain = if (line.isBackground) {
        false
    } else if (bracketMatch != null) {
        val m = bracketMatch.groupValues[1].trim()
        val b = bracketMatch.groupValues[2].trim()
        m.isNotBlank() && b.isNotBlank() && !m.startsWith("(") && !m.startsWith("[") && !m.startsWith("{")
    } else false

    val mainContent = when {
        line.isBackground -> ""
        hasValidMain -> bracketMatch!!.groupValues[1].trimEnd()
        else -> line.content.trimEnd()
    }
    val bracketContent = when {
        line.isBackground -> line.content.trimEnd()
        line.backgroundContent != null -> line.backgroundContent.trimEnd()
        hasValidMain -> bracketMatch!!.groupValues[2].trim()
        else -> null
    }

    val bgWords = when {
        line.backgroundWords.isNotEmpty() -> line.backgroundWords.map { it.copy(isBackground = true) }
        line.isBackground -> line.words.map { it.copy(isBackground = true) }
        else -> line.words.filter { it.isBackground }
    }
    val hasBgKaraoke = bgWords.isNotEmpty()
    val hasBracketLayer = !bracketContent.isNullOrBlank()
    val bracketTimingWords = if (hasBgKaraoke) {
        bgWords
    } else if (hasBracketLayer && isKaraoke) {
        val candidates = line.words.filter { it.charRange.first >= mainContent.length || it.isBackground }
        if (candidates.isNotEmpty()) {
            candidates
        } else {
            val tokens = bracketContent.split(" ").filter { it.isNotEmpty() }
            if (tokens.isNotEmpty() && line.words.size > tokens.size) line.words.takeLast(tokens.size) else emptyList()
        }
    } else emptyList()

    val mainTimingWords = when {
        line.words.any { it.isBackground } -> line.words.filter { !it.isBackground }
        hasValidMain -> line.words.filter { it.charRange.last <= mainContent.length && !it.isBackground }
        else -> line.words
    }

    val bgStartMs = (bracketTimingWords.map { it.absoluteStartTimeMs }.filter { it > 0L }.minOrNull()
        ?: bgWords.map { it.absoluteStartTimeMs }.filter { it > 0L }.minOrNull())
        ?.takeIf { it > 0L }
        ?: run {
            val mainWordsEnd = mainTimingWords.map { it.absoluteStartTimeMs + it.durationMs }.filter { it > 0L }.maxOrNull()
            if (mainWordsEnd != null && mainWordsEnd > lineStartMs) {
                mainWordsEnd
            } else {
                lineStartMs + ((lineEndMs - lineStartMs).coerceAtLeast(1000L) * 0.5f).toLong()
            }
        }

    val bgEndMs = (bracketTimingWords.map { it.absoluteStartTimeMs + it.durationMs }.filter { it > 0L }.maxOrNull()
        ?: bgWords.map { it.absoluteStartTimeMs + it.durationMs }.filter { it > 0L }.maxOrNull())
        ?.takeIf { it > bgStartMs }
        ?: lineEndMs.coerceAtLeast(bgStartMs + 1500L)

    return ParsedLyricLineParts(
        mainContent = mainContent,
        bracketContent = bracketContent,
        mainTimingWords = mainTimingWords,
        bracketTimingWords = bracketTimingWords,
        bgStartMs = bgStartMs,
        bgEndMs = bgEndMs,
        isStandaloneBackground = mainContent.isBlank(),
    )
}

internal fun buildMainVisualWords(
    mainTimingWords: List<LyricWord>,
    mainContent: String,
    lineStartMs: Long,
    lineEndMs: Long,
): List<VisualWord> {
    val validTimingWords = mainTimingWords.filter { it.absoluteStartTimeMs >= 0L && it.durationMs > 0L }
    if (validTimingWords.isNotEmpty()) {
        val list = ArrayList<VisualWord>(validTimingWords.size * 2)
        var lastIdx = 0
        validTimingWords.forEach { word ->
            val wStart = word.charRange.first.coerceIn(0, mainContent.length)
            val wEnd = (word.charRange.last + 1).coerceIn(0, mainContent.length)
            if (wStart > lastIdx) {
                val gapText = mainContent.substring(lastIdx, wStart)
                if (gapText.isNotEmpty()) {
                    val cleanGap = if (gapText.all { it.isWhitespace() }) " " else gapText.replace(LYRICS_WHITESPACE_REGEX, " ")
                    list.add(VisualWord(cleanGap, 0L, 0L, isTimed = false))
                }
            }
            val wordText = if (wEnd > wStart) mainContent.substring(wStart, wEnd) else word.text
            list.add(VisualWord(wordText, word.absoluteStartTimeMs, word.durationMs, isTimed = true))
            lastIdx = wEnd
        }
        if (lastIdx < mainContent.length) {
            val trailing = mainContent.substring(lastIdx).replace(LYRICS_WHITESPACE_REGEX, " ").trimEnd()
            if (trailing.isNotEmpty()) list.add(VisualWord(trailing, 0L, 0L, isTimed = false))
        }
        return list
    }

    val rawTokens = mainContent.split(" ")
    val nonSpaceTokens = rawTokens.filter { it.isNotEmpty() }
    if (nonSpaceTokens.isEmpty()) {
        return listOf(VisualWord(mainContent, lineStartMs, (lineEndMs - lineStartMs).coerceAtLeast(500L), isTimed = true))
    }
    val lineDuration = (lineEndMs - lineStartMs).coerceAtLeast(600L)
    val wordDur = (lineDuration / nonSpaceTokens.size).coerceAtLeast(150L)
    val list = ArrayList<VisualWord>(rawTokens.size * 2)
    var currentStart = lineStartMs
    rawTokens.forEachIndexed { idx, token ->
        if (token.isNotEmpty()) {
            list.add(VisualWord(token, currentStart, wordDur, isTimed = true))
            currentStart += wordDur
            if (idx < rawTokens.lastIndex) list.add(VisualWord(" ", 0L, 0L, isTimed = false))
        }
    }
    return list
}

internal fun buildBracketVisualWords(
    bracketTimingWords: List<LyricWord>,
    bracketContent: String?,
    bgStartMs: Long,
    bgEndMs: Long,
): List<VisualWord> {
    val content = bracketContent ?: return emptyList()
    val rawTokens = content.split(" ")
    val nonSpaceTokens = rawTokens.filter { it.isNotEmpty() }
    if (nonSpaceTokens.isEmpty()) {
        return listOf(VisualWord(content, bgStartMs, (bgEndMs - bgStartMs).coerceAtLeast(400L), isTimed = true))
    }
    val validTimingWords = bracketTimingWords.filter { it.absoluteStartTimeMs >= 0L && it.durationMs > 0L }
    if (validTimingWords.size >= nonSpaceTokens.size && nonSpaceTokens.size > 1) {
        val list = ArrayList<VisualWord>(rawTokens.size * 2)
        var timingIdx = 0
        rawTokens.forEachIndexed { idx, token ->
            if (token.isNotEmpty()) {
                val timing = validTimingWords.getOrNull(timingIdx)
                val wStart = timing?.absoluteStartTimeMs ?: bgStartMs
                val wDur = timing?.durationMs ?: ((bgEndMs - bgStartMs) / nonSpaceTokens.size).coerceAtLeast(150L)
                list.add(VisualWord(token, wStart, wDur, isTimed = true))
                timingIdx++
                if (idx < rawTokens.lastIndex) list.add(VisualWord(" ", 0L, 0L, isTimed = false))
            }
        }
        return list
    }
    val bgActiveDuration = (bgEndMs - bgStartMs).coerceAtLeast(300L)
    val totalChars = nonSpaceTokens.sumOf { it.length }.coerceAtLeast(1)
    val list = ArrayList<VisualWord>(rawTokens.size * 2)
    var currentStart = bgStartMs
    rawTokens.forEachIndexed { idx, token ->
        if (token.isNotEmpty()) {
            val dur = ((token.length.toFloat() / totalChars) * bgActiveDuration).toLong().coerceAtLeast(150L)
            list.add(VisualWord(token, currentStart, dur, isTimed = true))
            currentStart += dur
            if (idx < rawTokens.lastIndex) list.add(VisualWord(" ", 0L, 0L, isTimed = false))
        }
    }
    return list
}

internal fun computeKaraokeSweepCharHead(posMs: Long, spans: List<KaraokeTimedSpan>, totalLen: Int): Float {
    if (spans.isEmpty()) return totalLen.toFloat()
    if (posMs <= spans.first().startMs) return 0f
    if (posMs >= spans.last().endMs) return totalLen.toFloat()
    for (s in spans) {
        if (posMs < s.startMs) return s.startChar.toFloat()
        if (posMs <= s.endMs) {
            val dur = (s.endMs - s.startMs).coerceAtLeast(1L)
            val t = ((posMs - s.startMs).toFloat() / dur).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            return s.startChar + (s.endChar - s.startChar) * smooth
        }
    }
    return totalLen.toFloat()
}

/**
 * Deterministic, history-independent timeline evaluator shared by Share preview and MP4 export.
 *
 * Chains active-line transitions sequentially so when fast lyrics (e.g. rap) change lines before
 * the `780ms` scroll tween or `600ms` alpha/scale/blur transition finishes, the new transition
 * continues smoothly from the exact interrupted value — never snapping to a resting position.
 */
internal class LyricsMotionTimeline(
    private val lines: List<LyricLine>,
    lineEndTimes: List<Long>? = null,
) {
    private val eventTimes: LongArray
    private val eventActiveIndices: IntArray
    private val lineSweepStarts: LongArray
    private val lineSweepEnds: LongArray
    private val bgScratch = FloatArray(2)

    // Incremental O(1)-step cursor cache per row for staggerLagPxAt (exact parity on forward playback/export;
    // falls back to full deterministic replay on backward seek or layout change).
    private val staggerLastPosMs = LongArray(lines.size) { Long.MIN_VALUE }
    private val staggerHash = IntArray(lines.size)
    private val staggerEventIdx = IntArray(lines.size)
    private val staggerLag = FloatArray(lines.size)
    private val staggerVel = FloatArray(lines.size)
    private val staggerLastScroll = FloatArray(lines.size)
    private val staggerFromScroll = FloatArray(lines.size)
    private val staggerTargetScroll = FloatArray(lines.size)
    private val staggerTransStartMs = LongArray(lines.size)

    init {
        lineSweepStarts = LongArray(lines.size) { i -> lines[i].startTimeMs }
        lineSweepEnds = LongArray(lines.size) { i ->
            val fallbackEnd = lineEndTimes?.getOrNull(i)
                ?: lines.getOrNull(i + 1)?.startTimeMs
                ?: (lines[i].startTimeMs + 5000L)
            getLineSweepEndTimeMs(lines[i], fallbackEnd)
        }

        // Collect both line starts and unblocked sweep-end handoffs so overlapping lines
        // still trigger scroll + focus transitions when the preceding line finishes.
        val candidateTimes = ArrayList<Long>(lines.size * 2)
        var prevMainSweepEnd = Long.MIN_VALUE
        for (i in lines.indices) {
            val line = lines[i]
            if (line.isInterlude || line.isBackground) continue
            val t = line.startTimeMs
            candidateTimes.add(t)
            if (prevMainSweepEnd > t) {
                candidateTimes.add(prevMainSweepEnd)
            }
            if (lineSweepEnds[i] > prevMainSweepEnd) {
                prevMainSweepEnd = lineSweepEnds[i]
            }
        }
        candidateTimes.sort()

        val times = ArrayList<Long>(candidateTimes.size)
        val indices = ArrayList<Int>(candidateTimes.size)
        var lastActive = -1
        var lastTime = Long.MIN_VALUE
        for (t in candidateTimes) {
            if (t == lastTime) continue
            lastTime = t
            val resolved = computeActiveLineIndex(t, lines)
            if (resolved >= 0 && resolved != lastActive) {
                times.add(t)
                indices.add(resolved)
                lastActive = resolved
            }
        }
        eventTimes = times.toLongArray()
        eventActiveIndices = indices.toIntArray()
    }

    val eventCount: Int get() = eventTimes.size

    fun activeIndexAt(posMs: Long): Int = computeActiveLineIndex(posMs, lines)

    /**
     * Evaluates the exact scroll position (in px) at [posMs], chaining interrupted `780ms`
     * cubic-eased scroll transitions smoothly when rapid lines overlap.
     */
    fun scrollOffsetPxAt(
        posMs: Long,
        lineTopsPx: FloatArray,
        anchorOffsetPx: Float,
        maxScrollPx: Float,
    ): Float {
        if (eventTimes.isEmpty() || lineTopsPx.isEmpty()) return 0f

        fun targetFor(activeIdx: Int): Float {
            val top = lineTopsPx.getOrElse(activeIdx) { 0f }
            return (top - anchorOffsetPx).coerceIn(0f, maxScrollPx.coerceAtLeast(0f))
        }

        // First line snaps straight to its anchor without fly-in (matching native isInitial)
        var fromScroll = targetFor(eventActiveIndices[0])
        var targetScroll = fromScroll
        var transitionStartMs = eventTimes[0]
        var started = false

        for (e in eventTimes.indices) {
            val t = eventTimes[e]
            if (t > posMs) break
            val nextTarget = targetFor(eventActiveIndices[e])
            if (!started) {
                fromScroll = nextTarget
                targetScroll = nextTarget
                transitionStartMs = t
                started = true
            } else {
                val p = ((t - transitionStartMs).toFloat() / LyricsMotionSpec.SCROLL_DURATION_MS).coerceIn(0f, 1f)
                val eased = LyricsMotionSpec.ScrollEasing.transform(p)
                fromScroll += (targetScroll - fromScroll) * eased
                targetScroll = nextTarget
                transitionStartMs = t
            }
        }

        if (!started) return targetFor(eventActiveIndices[0])
        val p = ((posMs - transitionStartMs).toFloat() / LyricsMotionSpec.SCROLL_DURATION_MS).coerceIn(0f, 1f)
        val eased = LyricsMotionSpec.ScrollEasing.transform(p)
        return fromScroll + (targetScroll - fromScroll) * eased
    }

    private fun computeLayoutHash(lineTopsPx: FloatArray, anchorOffsetPx: Float, maxScrollPx: Float): Int {
        var h = anchorOffsetPx.toRawBits()
        h = 31 * h + maxScrollPx.toRawBits()
        h = 31 * h + lineTopsPx.size
        if (lineTopsPx.isNotEmpty()) {
            h = 31 * h + lineTopsPx[0].toRawBits()
            h = 31 * h + lineTopsPx[lineTopsPx.lastIndex].toRawBits()
            if (lineTopsPx.size > 2) h = 31 * h + lineTopsPx[lineTopsPx.size / 2].toRawBits()
        }
        return h
    }

    /**
     * Computes deterministic critically-damped stagger lag (px) for [rowIndex] below the active
     * anchor row using the exact recurrence from native `LyricsStagger.kt`.
     * Uses an incremental per-row cursor cache during forward playback/export (`O(1)` per frame
     * instead of replaying from event 1), while falling back to full replay on backward seek or
     * layout change — preserving exact determinism for every timestamp.
     */
    fun staggerLagPxAt(
        posMs: Long,
        rowIndex: Int,
        lineTopsPx: FloatArray,
        anchorOffsetPx: Float,
        maxScrollPx: Float,
    ): Float {
        if (eventTimes.size <= 1 || rowIndex <= 0 || lineTopsPx.isEmpty()) return 0f
        if (posMs <= eventTimes[1]) return 0f

        fun targetFor(activeIdx: Int): Float =
            (lineTopsPx.getOrElse(activeIdx) { 0f } - anchorOffsetPx).coerceIn(0f, maxScrollPx.coerceAtLeast(0f))

        val canCache = rowIndex in staggerLastPosMs.indices
        val hash = if (canCache) computeLayoutHash(lineTopsPx, anchorOffsetPx, maxScrollPx) else 0
        if (canCache && staggerLastPosMs[rowIndex] == posMs && staggerHash[rowIndex] == hash) {
            return staggerLag[rowIndex]
        }

        val resume = canCache &&
            staggerLastPosMs[rowIndex] != Long.MIN_VALUE &&
            posMs > staggerLastPosMs[rowIndex] &&
            staggerHash[rowIndex] == hash

        var startEvent = 1
        var fromScroll = targetFor(eventActiveIndices[0])
        var targetScroll = fromScroll
        var transitionStartMs = eventTimes[0]
        var lag = 0f
        var v = 0f
        var resumeFromMs = 0L
        var resumeScroll = 0f
        var hasResumePoint = false

        if (resume) {
            startEvent = staggerEventIdx[rowIndex]
            fromScroll = staggerFromScroll[rowIndex]
            targetScroll = staggerTargetScroll[rowIndex]
            transitionStartMs = staggerTransStartMs[rowIndex]
            lag = staggerLag[rowIndex]
            v = staggerVel[rowIndex]
            resumeFromMs = staggerLastPosMs[rowIndex]
            resumeScroll = staggerLastScroll[rowIndex]
            hasResumePoint = true
        }

        val scrollSpanMs = LyricsMotionSpec.SCROLL_DURATION_MS.toFloat()
        var lastEventRan = startEvent
        var lastScrollOut = resumeScroll

        for (e in startEvent until eventTimes.size) {
            val t = eventTimes[e]
            if (t >= posMs) break

            val anchorIdx = eventActiveIndices[e]
            var elapsedMs: Float
            var lastScroll: Float

            if (hasResumePoint && e == startEvent) {
                hasResumePoint = false
                elapsedMs = (resumeFromMs - transitionStartMs).toFloat().coerceAtLeast(0f)
                lastScroll = resumeScroll
            } else {
                val prevP = ((t - transitionStartMs).toFloat() / LyricsMotionSpec.SCROLL_DURATION_MS).coerceIn(0f, 1f)
                val prevCur = fromScroll + (targetScroll - fromScroll) * LyricsMotionSpec.ScrollEasing.transform(prevP)
                val nextTarget = targetFor(anchorIdx)
                fromScroll = prevCur
                targetScroll = nextTarget
                transitionStartMs = t
                elapsedMs = 0f
                lastScroll = prevCur
            }

            val endMs = if (e + 1 < eventTimes.size) minOf(eventTimes[e + 1], posMs) else posMs
            val spanMs = (endMs - transitionStartMs).toFloat()
            val k = (rowIndex - anchorIdx).coerceIn(1, LyricsMotionSpec.STAGGER_MAX_ROWS)
            val omega = 1000f / (LyricsMotionSpec.STAGGER_LAG_PER_ROW_MS * k)

            while (elapsedMs < spanMs) {
                val stillScrolling = elapsedMs < scrollSpanMs && rowIndex > anchorIdx
                if (!stillScrolling && lag == 0f && v == 0f) {
                    break
                }
                val stepEndMs = minOf(elapsedMs + STAGGER_SUBSTEP_MS, spanMs)
                val dtMs = stepEndMs - elapsedMs
                if (dtMs <= 0f) break

                if (stillScrolling) {
                    val p = (stepEndMs / scrollSpanMs).coerceIn(0f, 1f)
                    val curScroll = fromScroll + (targetScroll - fromScroll) * LyricsMotionSpec.ScrollEasing.transform(p)
                    val dScroll = curScroll - lastScroll
                    lastScroll = curScroll
                    if (dScroll != 0f) {
                        lag += dScroll
                    }
                }

                if (lag != 0f || v != 0f) {
                    val dt = dtMs / 1000f
                    val decay = exp(-omega * dt)
                    val tmp = (v + omega * lag) * dt
                    val nextLag = (lag + tmp) * decay
                    val nextV = (v - omega * tmp) * decay
                    if (abs(nextLag) < 0.3f && abs(nextV) < 4f) {
                        lag = 0f
                        v = 0f
                    } else {
                        lag = nextLag
                        v = nextV
                    }
                }
                elapsedMs = stepEndMs
            }

            lastEventRan = e
            lastScrollOut = lastScroll
        }

        if (canCache) {
            staggerLastPosMs[rowIndex] = posMs
            staggerHash[rowIndex] = hash
            staggerEventIdx[rowIndex] = lastEventRan
            staggerLag[rowIndex] = lag
            staggerVel[rowIndex] = v
            staggerLastScroll[rowIndex] = lastScrollOut
            staggerFromScroll[rowIndex] = fromScroll
            staggerTargetScroll[rowIndex] = targetScroll
            staggerTransStartMs[rowIndex] = transitionStartMs
        }
        return lag
    }

    /**
     * Evaluates `(alpha, scale, blurDp)` for [lineIndex] at [posMs], chaining interrupted `600ms`
     * transitions smoothly across rapid line changes (e.g. rap verses).
     */
    fun evaluateLineStateAt(lineIndex: Int, posMs: Long, out: FloatArray) {
        if (eventTimes.isEmpty() || lineIndex !in lines.indices) {
            out[0] = LyricsMotionSpec.ALPHA_FUTURE_OTHER
            out[1] = LyricsMotionSpec.SCALE_FUTURE
            out[2] = LyricsMotionSpec.BLUR_OTHER_DP
            return
        }

        val sweepStart = lineSweepStarts[lineIndex]
        val sweepEnd = lineSweepEnds[lineIndex]
        val hasSweep = sweepEnd > sweepStart

        fun isVisuallyActiveAt(activeIdx: Int, t: Long): Boolean =
            lineIndex == activeIdx || (hasSweep && t in sweepStart until sweepEnd)

        val firstActive = eventActiveIndices[0]
        val firstVis = isVisuallyActiveAt(firstActive, eventTimes[0])
        var curAlpha = LyricsMotionSpec.targetAlpha(firstVis, lineIndex < firstActive, abs(lineIndex - firstActive))
        var curScale = LyricsMotionSpec.targetScale(firstVis, lineIndex < firstActive)
        var curBlur = LyricsMotionSpec.targetBlurDp(firstVis, abs(lineIndex - firstActive))

        var targetAlpha = curAlpha
        var targetScale = curScale
        var targetBlur = curBlur
        var startMs = eventTimes[0]
        var started = false
        var activeNow = firstActive

        fun stepTo(t: Long, nextActive: Int) {
            activeNow = nextActive
            val vis = isVisuallyActiveAt(nextActive, t)
            val nextAlpha = LyricsMotionSpec.targetAlpha(vis, lineIndex < nextActive, abs(lineIndex - nextActive))
            val nextScale = LyricsMotionSpec.targetScale(vis, lineIndex < nextActive)
            val nextBlur = LyricsMotionSpec.targetBlurDp(vis, abs(lineIndex - nextActive))

            if (!started) {
                curAlpha = nextAlpha; targetAlpha = nextAlpha
                curScale = nextScale; targetScale = nextScale
                curBlur = nextBlur; targetBlur = nextBlur
                startMs = t
                started = true
            } else if (nextAlpha != targetAlpha || nextScale != targetScale || nextBlur != targetBlur) {
                val p = ((t - startMs).toFloat() / LyricsMotionSpec.TRANSITION_DURATION_MS).coerceIn(0f, 1f)
                val eased = LyricsMotionSpec.TransitionEasing.transform(p)
                curAlpha += (targetAlpha - curAlpha) * eased
                curScale += (targetScale - curScale) * eased
                curBlur += (targetBlur - curBlur) * eased
                targetAlpha = nextAlpha
                targetScale = nextScale
                targetBlur = nextBlur
                startMs = t
            }
        }

        // Merge eventTimes with this line's sweep [start, end) in chronological order (zero allocs)
        var handledSweepStart = !hasSweep || sweepStart <= eventTimes[0] || sweepStart > posMs
        var handledSweepEnd = !hasSweep || sweepEnd <= eventTimes[0] || sweepEnd > posMs

        for (e in eventTimes.indices) {
            val t = eventTimes[e]
            if (t > posMs) break
            while (!handledSweepStart && sweepStart < t) {
                handledSweepStart = true
                stepTo(sweepStart, activeNow)
            }
            while (!handledSweepEnd && sweepEnd < t) {
                handledSweepEnd = true
                stepTo(sweepEnd, activeNow)
            }
            if (!handledSweepStart && sweepStart == t) handledSweepStart = true
            if (!handledSweepEnd && sweepEnd == t) handledSweepEnd = true
            stepTo(t, eventActiveIndices[e])
        }
        while (!handledSweepStart) {
            handledSweepStart = true
            stepTo(sweepStart, activeNow)
        }
        while (!handledSweepEnd) {
            handledSweepEnd = true
            stepTo(sweepEnd, activeNow)
        }

        if (started) {
            val p = ((posMs - startMs).toFloat() / LyricsMotionSpec.TRANSITION_DURATION_MS).coerceIn(0f, 1f)
            val eased = LyricsMotionSpec.TransitionEasing.transform(p)
            out[0] = curAlpha + (targetAlpha - curAlpha) * eased
            out[1] = curScale + (targetScale - curScale) * eased
            out[2] = curBlur + (targetBlur - curBlur) * eased
        } else {
            out[0] = curAlpha
            out[1] = curScale
            out[2] = curBlur
        }
    }

    /**
     * Exact analytical unit step response for Compose's `spring(dampingRatio, stiffness)` so BG
     * vocal enter/exit motion matches native `KaraokeLyricsView` identically from `posMs` alone.
     */
    private fun springStepResponse(elapsedSec: Float, dampingRatio: Float, stiffness: Float): Float {
        if (elapsedSec <= 0f) return 0f
        val omegaN = sqrt(stiffness)
        return if (dampingRatio < 1f) {
            val disc = sqrt(1f - dampingRatio * dampingRatio)
            val omegaD = omegaN * disc
            val env = exp(-dampingRatio * omegaN * elapsedSec)
            1f - env * (cos(omegaD * elapsedSec) + (dampingRatio / disc) * sin(omegaD * elapsedSec))
        } else {
            val env = exp(-omegaN * elapsedSec)
            1f - env * (1f + omegaN * elapsedSec)
        }
    }

    /**
     * Evaluates deterministic BG vocal `(fadeAlpha, spatialProgress)` matching native
     * `KaraokeLyricsView`'s `AnimatedVisibility` specs:
     * - Enter: `fadeIn(tween(260ms, FastOutSlowInEasing))` + `spring(LowBouncy=0.75, MediumLow=400)`
     * - Exit: `fadeOut(tween(200ms, FastOutSlowInEasing))` + `spring(NoBouncy=1.0, Medium=1500)`
     *   chained seamlessly from the exact interrupted enter value if a BG vocal is very short.
     */
    fun bgVocalStateAt(
        posMs: Long,
        bgStartMs: Long,
        bgEndMs: Long,
        isStandalone: Boolean,
        out: FloatArray,
    ) {
        if (isStandalone) {
            out[0] = 1f
            out[1] = 1f
            return
        }
        val showStart = bgStartMs - LyricsMotionSpec.BG_LEAD_IN_MS
        val hideStart = bgEndMs + LyricsMotionSpec.BG_TAIL_OUT_MS
        if (posMs <= showStart) {
            out[0] = 0f
            out[1] = 0f
            return
        }
        if (posMs < hideStart) {
            val enterElapsedMs = posMs - showStart
            val fadeT = (enterElapsedMs.toFloat() / LyricsMotionSpec.BG_ENTER_MS).coerceIn(0f, 1f)
            out[0] = LyricsMotionSpec.TransitionEasing.transform(fadeT)
            val springVal = springStepResponse(enterElapsedMs / 1000f, dampingRatio = 0.75f, stiffness = 400f)
            out[1] = if (enterElapsedMs >= 800L) 1f else springVal.coerceIn(0f, 1.06f)
            return
        }
        val enterDurAtHideMs = (hideStart - showStart).coerceAtLeast(0L)
        val fadeAtHide = LyricsMotionSpec.TransitionEasing.transform(
            (enterDurAtHideMs.toFloat() / LyricsMotionSpec.BG_ENTER_MS).coerceIn(0f, 1f)
        )
        val spatialAtHide = if (enterDurAtHideMs >= 800L) {
            1f
        } else {
            springStepResponse(enterDurAtHideMs / 1000f, dampingRatio = 0.75f, stiffness = 400f).coerceIn(0f, 1.06f)
        }
        val exitElapsedMs = posMs - hideStart
        val exitFadeT = (exitElapsedMs.toFloat() / LyricsMotionSpec.BG_EXIT_MS).coerceIn(0f, 1f)
        out[0] = fadeAtHide * (1f - LyricsMotionSpec.TransitionEasing.transform(exitFadeT))
        val exitDecay = 1f - springStepResponse(exitElapsedMs / 1000f, dampingRatio = 1.0f, stiffness = 1500f)
        val spatial = spatialAtHide * exitDecay
        out[1] = if (exitElapsedMs >= 500L || spatial < 0.002f) 0f else spatial.coerceIn(0f, 1.06f)
    }

    /**
     * Deterministic BG vocal appear/disappear fade progress (0f..1f) matching native timing & durations.
     */
    fun bgVocalProgressAt(posMs: Long, bgStartMs: Long, bgEndMs: Long, isStandalone: Boolean): Float {
        bgVocalStateAt(posMs, bgStartMs, bgEndMs, isStandalone, bgScratch)
        return bgScratch[0]
    }
}

/**
 * Single-Text line sweep shared identically by native `KaraokeLyricsView`, Share preview, and MP4
 * export: 1 dim base `Text` + (only when active/sweeping) 1 offscreen lit `Text` clipped via reused
 * `Path.rewind()` + `DstIn` soft gradient head.
 */
@Composable
internal fun KaraokeLineSweepText(
    words: List<VisualWord>,
    isLineActive: Boolean,
    currentPositionMsProvider: () -> Long,
    softEdgePx: Float,
    litColor: Color,
    dimColor: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val (fullText, timedSpans) = remember(words) {
        val sb = StringBuilder()
        val spans = ArrayList<KaraokeTimedSpan>(words.size)
        for (w in words) {
            val start = sb.length
            sb.append(w.text)
            val end = sb.length
            if (w.isTimed && end > start) {
                spans.add(
                    KaraokeTimedSpan(
                        startMs = w.startTimeMs,
                        endMs = w.startTimeMs + w.durationMs.coerceAtLeast(1L),
                        startChar = start,
                        endChar = end,
                    )
                )
            }
        }
        sb.toString() to spans
    }

    val layoutHolder = remember(fullText, textStyle) { arrayOfNulls<TextLayoutResult>(1) }
    val sungPath = remember { Path() }

    Box(modifier = modifier) {
        Text(
            text = fullText,
            style = textStyle,
            color = dimColor,
            softWrap = true,
            maxLines = Int.MAX_VALUE,
            onTextLayout = { layoutHolder[0] = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (isLineActive && fullText.isNotEmpty()) {
            Text(
                text = fullText,
                style = textStyle,
                color = litColor,
                softWrap = true,
                maxLines = Int.MAX_VALUE,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val layout = layoutHolder[0] ?: return@drawWithContent
                        val pos = currentPositionMsProvider()
                        val h = computeKaraokeSweepCharHead(pos, timedSpans, fullText.length)
                        if (h <= 0f) return@drawWithContent
                        if (h >= fullText.length.toFloat()) {
                            drawContent()
                            return@drawWithContent
                        }

                        val textLen = fullText.length
                        val headOffset = h.toInt().coerceIn(0, textLen)
                        val headLine = layout.getLineForOffset(headOffset.coerceAtMost(textLen - 1))
                        val rtl = layout.getParagraphDirection(headLine) == ResolvedTextDirection.Rtl
                        val flow = if (rtl) -1f else 1f

                        val baseOffset = headOffset.coerceAtMost(textLen - 1)
                        val frac = (h - headOffset).coerceIn(0f, 1f)
                        val x0 = layout.getHorizontalPosition(baseOffset, true)
                        val x1 = if (baseOffset + 1 <= layout.getLineEnd(headLine, true)) {
                            layout.getHorizontalPosition((baseOffset + 1).coerceAtMost(textLen), true)
                        } else x0
                        val headX = x0 + (x1 - x0) * frac

                        val lineTop = layout.getLineTop(headLine)
                        val lineBottom = layout.getLineBottom(headLine)
                        val fromX = headX - softEdgePx * flow
                        val toX = headX + (softEdgePx * 0.25f) * flow

                        sungPath.rewind()
                        for (l in 0..headLine) {
                            var left = layout.getLineLeft(l)
                            var right = layout.getLineRight(l)
                            if (l == headLine) {
                                if (rtl) left = maxOf(toX, left) else right = minOf(toX, right)
                            }
                            if (right > left) {
                                val lTop = layout.getLineTop(l)
                                val lBot = layout.getLineBottom(l)
                                sungPath.moveTo(left, lTop)
                                sungPath.lineTo(right, lTop)
                                sungPath.lineTo(right, lBot)
                                sungPath.lineTo(left, lBot)
                                sungPath.close()
                            }
                        }

                        clipPath(sungPath) {
                            this@drawWithContent.drawContent()
                        }

                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Black,
                                1f to Color.Transparent,
                                startX = fromX,
                                endX = toX,
                            ),
                            topLeft = Offset(minOf(fromX, toX), lineTop),
                            size = Size(abs(toX - fromX).coerceAtLeast(1f), (lineBottom - lineTop).coerceAtLeast(1f)),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }
    }
}

/**
 * Shared lyric line visual used by both native `KaraokeLyricsView` and Share `LyricsVideoCard`
 * (preview + MP4 export) so main text, word sweep, BG vocals, spacing, scale origin, and blur
 * stay 1:1. `showRomanization` is always `false` in Share.
 *
 * Uses `Modifier.blur` directly (which is a no-op below Android 12 / API 31 — no fallback blur).
 */
@Composable
internal fun SharedShareLyricsLineRow(
    line: LyricLine,
    parts: ParsedLyricLineParts,
    visualWords: List<VisualWord>,
    bracketVisualWords: List<VisualWord>,
    lineTextAlign: TextAlign,
    isKaraoke: Boolean,
    isVisuallyActive: Boolean,
    isBracketActive: Boolean,
    bgVocalStateProvider: (FloatArray) -> Unit,
    bgVocalHeightProvider: (() -> Float)? = null,
    alphaProvider: () -> Float,
    scaleProvider: () -> Float,
    translationYProvider: () -> Float,
    blurDp: Float,
    mainFontFamily: FontFamily,
    bgFontFamily: FontFamily,
    unit: Float,
    contentColor: Color,
    density: Density,
    currentPositionMsProvider: () -> Long,
    activeLineFx: Modifier = Modifier,
    modifier: Modifier = Modifier,
    mainFontSp: Float = LyricsMotionSpec.MAIN_FONT_SP,
    mainLineHeightSp: Float = LyricsMotionSpec.MAIN_LINE_HEIGHT_SP,
    bgFontSp: Float = LyricsMotionSpec.BG_FONT_SP,
    bgLineHeightSp: Float = LyricsMotionSpec.BG_LINE_HEIGHT_SP,
    linePadStartDp: Float = LyricsMotionSpec.LINE_PAD_START_DP,
    linePadEndDp: Float = LyricsMotionSpec.LINE_PAD_END_DP,
    linePadVertDp: Float = LyricsMotionSpec.LINE_PAD_VERT_DP,
) {
    val isAlignEnd = lineTextAlign == TextAlign.End || lineTextAlign == TextAlign.Right
    val isAlignCenter = lineTextAlign == TextAlign.Center
    val pivotX = when {
        isAlignCenter -> 0.5f
        isAlignEnd -> 1f
        else -> 0f
    }
    val horizontalAlign = when {
        isAlignCenter -> Alignment.CenterHorizontally
        isAlignEnd -> Alignment.End
        else -> Alignment.Start
    }
    val dimColor = contentColor.copy(alpha = LyricsMotionSpec.MAIN_DIM_ALPHA)
    val litColor = contentColor
    val bgLitColor = contentColor.copy(alpha = LyricsMotionSpec.BG_LIT_ALPHA)
    val bgDimColor = contentColor.copy(alpha = LyricsMotionSpec.BG_DIM_ALPHA)

    val mainStyle = remember(mainFontFamily, unit, isVisuallyActive, lineTextAlign, mainFontSp, mainLineHeightSp) {
        TextStyle(
            fontFamily = mainFontFamily,
            fontSize = (mainFontSp * unit).sp,
            fontWeight = if (isVisuallyActive) FontWeight.Bold else FontWeight.SemiBold,
            lineHeight = (mainLineHeightSp * unit).sp,
            letterSpacing = (LyricsMotionSpec.MAIN_LETTER_SPACING_SP * unit).sp,
            textAlign = lineTextAlign,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    }
    val bgStyle = remember(bgFontFamily, unit, lineTextAlign, bgFontSp, bgLineHeightSp) {
        TextStyle(
            fontFamily = bgFontFamily,
            fontSize = (bgFontSp * unit).sp,
            fontWeight = FontWeight.Medium,
            fontStyle = FontStyle.Italic,
            lineHeight = (bgLineHeightSp * unit).sp,
            letterSpacing = (LyricsMotionSpec.BG_LETTER_SPACING_SP * unit).sp,
            textAlign = lineTextAlign,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    }

    val padStart = (if (isAlignEnd) linePadEndDp else linePadStartDp) * unit
    val padEnd = (if (isAlignEnd) linePadStartDp else linePadEndDp) * unit
    val padVert = linePadVertDp * unit
    val bgStateScratch = remember { FloatArray(2) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = translationYProvider()
                alpha = alphaProvider()
                val s = scaleProvider()
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(pivotX, 0.5f)
                clip = false
            }
            .padding(
                start = if (isAlignCenter) (linePadStartDp * unit).dp else padStart.dp,
                end = if (isAlignCenter) (linePadEndDp * unit).dp else padEnd.dp,
                top = padVert.dp,
                bottom = padVert.dp,
            )
            .then(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.05f) {
                    Modifier.blur(blurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                }
            ),
        horizontalAlignment = horizontalAlign,
    ) {
        if (parts.mainContent.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().then(activeLineFx)) {
                if (isKaraoke) {
                    KaraokeLineSweepText(
                        words = visualWords,
                        isLineActive = isVisuallyActive,
                        currentPositionMsProvider = currentPositionMsProvider,
                        softEdgePx = with(density) { (18f * unit).dp.toPx() },
                        litColor = litColor,
                        dimColor = dimColor,
                        textStyle = mainStyle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = parts.mainContent,
                        style = mainStyle,
                        color = if (isVisuallyActive) litColor else dimColor,
                        softWrap = true,
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // BG vocals (NEVER romanized lyrics — strictly excluded from Share).
        // Driven purely in layout + draw phases (expandVertically + clip + slide + scale + fade)
        // to match native KaraokeLyricsView without frame-0 snap or per-frame recomposition.
        if (parts.bracketContent != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val heightFraction = if (bgVocalHeightProvider != null) {
                            bgVocalHeightProvider().coerceIn(0f, 1f)
                        } else {
                            bgVocalStateProvider(bgStateScratch)
                            bgStateScratch[1].coerceIn(0f, 1f)
                        }
                        val visibleHeight = (placeable.height * heightFraction).roundToInt().coerceAtLeast(0)
                        layout(placeable.width, visibleHeight) {
                            if (heightFraction > 0.001f) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                    }
                    .graphicsLayer {
                        bgVocalStateProvider(bgStateScratch)
                        val fadeAlpha = bgStateScratch[0].coerceIn(0f, 1f)
                        val spatial = bgStateScratch[1]
                        alpha = fadeAlpha
                        val bgScale = 0.90f + 0.10f * spatial
                        scaleX = bgScale
                        scaleY = bgScale
                        translationY = (1f - spatial) * (size.height * 0.5f)
                        transformOrigin = TransformOrigin(pivotX, 0f)
                    },
            ) {
                Column(
                    horizontalAlignment = horizontalAlign,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Spacer(modifier = Modifier.height((4f * unit).dp))
                    KaraokeLineSweepText(
                        words = bracketVisualWords,
                        isLineActive = isBracketActive,
                        currentPositionMsProvider = currentPositionMsProvider,
                        softEdgePx = with(density) { (14f * unit).dp.toPx() },
                        litColor = bgLitColor,
                        dimColor = bgDimColor,
                        textStyle = bgStyle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
