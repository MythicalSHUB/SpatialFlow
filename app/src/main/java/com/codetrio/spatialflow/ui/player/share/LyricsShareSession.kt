// LyricsShareSession.kt
//
// State coordinator for the lyrics share picker session:
// Tracks selected line range, word counting, sweep starting index, flight target coordinates,
// and connects to the ShareChoreography master clock.
// Lyrics share session state and selection rules.

package com.codetrio.spatialflow.ui.player.share

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import com.codetrio.spatialflow.data.lyrics.LyricLine

internal data class ShareSong(val title: String, val artist: String, val thumbnailUrl: String?)

internal enum class ShareStyle(val maxWords: Int) {
    Card(50),
    Cinematic(120),
}

internal val ShareWordLimit = ShareStyle.entries.maxOf { it.maxWords }
internal const val ShareLineLimit = 12
internal const val ShareCharLimit = 450

@Stable
internal class LyricsShareSession(
    val song: ShareSong,
    val lines: List<String>,
    val entries: List<LyricLine>,
    val held: Int,
    val flightSource: ShareFlightSource?,
) {
    /** words and characters before each line, so any run of lines is counted in one subtraction */
    private val wordsBefore = IntArray(lines.size + 1).also { sums ->
        lines.forEachIndexed { i, line -> sums[i + 1] = sums[i] + wordsOf(line).size }
    }
    private val charsBefore = IntArray(lines.size + 1).also { sums ->
        lines.forEachIndexed { i, line -> sums[i + 1] = sums[i] + line.length }
    }

    /** The picked lines. Always one unbroken run, so a share reads as a real passage of the song. */
    var range by mutableStateOf<IntRange?>(if (held in lines.indices) held..held else null)
        private set

    /** Where the last change started, so the rows it touched can light up one after another from there. */
    var sweepFrom by mutableIntStateOf(held)
        private set

    var style by mutableStateOf(ShareStyle.Card)

    /** colours taken from the cover, strongest first */
    var palette by mutableStateOf<List<Color>>(emptyList())

    /** Theme styling colors provided by the bottom sheet for flight and picker rows */
    var targetRowContainerColor by mutableStateOf(Color(0x596366F1))
    var targetRowTextColor by mutableStateOf(Color.White)
    var unselectedRowContainerColor by mutableStateOf(Color(0x38FFFFFF))
    var unselectedRowTextColor by mutableStateOf(Color(0xC7FFFFFF))

    /** the held line's row in the picker, so the flying copy knows where to land */
    var flightTarget by mutableStateOf<LayoutCoordinates?>(null)

    val choreography = ShareChoreography(held = held, hasFlight = flightSource != null, lineCount = lines.size)

    val chosen: List<Pair<Int, String>> by derivedStateOf { range?.map { it to lines[it] }.orEmpty() }
    val lineCount: Int by derivedStateOf { range?.let { it.last - it.first + 1 } ?: 0 }
    val wordCount: Int by derivedStateOf { range?.let(::wordsIn) ?: 0 }

    /** True once the run can't grow: a neighbour is there but won't fit, and the other side is too or has no more lines. */
    val atLimit: Boolean by derivedStateOf {
        val r = range ?: return@derivedStateOf false
        val above = r.first - 1
        val below = r.last + 1
        val blockedAbove = above in lines.indices && !canPick(above)
        val blockedBelow = below in lines.indices && !canPick(below)
        (blockedAbove || blockedBelow) &&
            (blockedAbove || above !in lines.indices) &&
            (blockedBelow || below !in lines.indices)
    }

    private fun wordsIn(lines: IntRange): Int = wordsBefore[lines.last + 1] - wordsBefore[lines.first]
    private fun charsIn(lines: IntRange): Int = charsBefore[lines.last + 1] - charsBefore[lines.first]

    fun isPicked(line: Int): Boolean = range?.contains(line) == true

    fun fits(style: ShareStyle): Boolean = wordCount <= style.maxWords

    /** Picked, but past what a card holds: only Cinematic can show this line. */
    fun pastCard(line: Int): Boolean {
        val r = range ?: return false
        return line in r && wordsIn(r.first..line) > ShareStyle.Card.maxWords
    }

    /**
     * Whether tapping this line would work. Picking a line away from the run picks every line in
     * between too, so the whole stretch has to fit.
     */
    fun canPick(line: Int): Boolean {
        if (line !in lines.indices) return false
        val r = range ?: return true
        if (line in r) return true
        val candidate = minOf(r.first, line)..maxOf(r.last, line)
        val lineCount = candidate.last - candidate.first + 1
        return lineCount <= ShareLineLimit &&
            charsIn(candidate) <= ShareCharLimit &&
            wordsIn(candidate) <= ShareWordLimit
    }

    /** Resets selection back to the initially held line. */
    fun resetToHeld() {
        if (lines.isEmpty()) return
        val idx = held.coerceIn(lines.indices)
        sweepFrom = idx
        range = idx..idx
    }

    /**
     * Picks or unpicks a line and hands back whether anything changed. A line past a gap fills the
     * gap. Unpicking a line in the middle drops it and the shorter side with it, since the run
     * can't have a hole in it.
     */
    fun toggle(line: Int): Boolean {
        if (!canPick(line)) return false
        val r = range
        sweepFrom = when {
            r == null || line in r -> line
            line < r.first -> r.first
            else -> r.last
        }
        range = when {
            r == null -> line..line
            line !in r -> minOf(r.first, line)..maxOf(r.last, line)
            r.first == r.last -> null
            line == r.first -> (r.first + 1)..r.last
            line == r.last -> r.first..(r.last - 1)
            line - r.first < r.last - line -> (line + 1)..r.last
            else -> r.first..(line - 1)
        }
        return true
    }

    /** How much of the lyrics page's own copy of a line should show while the share is open. */
    fun lyricsLineAlpha(lyricIndex: Int): Float =
        if (flightSource?.lyricIndex == lyricIndex) choreography.sourceAlpha() else 1f
}

internal fun wordsOf(line: String): List<String> = line.split(' ', '\t').filter { it.isNotEmpty() }

