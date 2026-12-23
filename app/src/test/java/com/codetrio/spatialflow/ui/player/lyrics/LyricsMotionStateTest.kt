package com.codetrio.spatialflow.ui.player.lyrics

import androidx.compose.ui.text.style.TextAlign
import com.codetrio.spatialflow.data.lyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LyricsMotionStateTest {

    @Test
    fun singerAlignment_singleDoubleTriple_andGroupV1000BeforeV2() {
        val single = listOf(LyricLine(0L, "Hello", agent = "v1"))
        assertEquals(listOf(TextAlign.Start), resolveSingerAlignments(single))

        val duet = listOf(
            LyricLine(0L, "Line A", agent = "v1"),
            LyricLine(1000L, "Line B", agent = "v2"),
        )
        assertEquals(listOf(TextAlign.Start, TextAlign.End), resolveSingerAlignments(duet))

        val trio = listOf(
            LyricLine(0L, "Line A", agent = "v1"),
            LyricLine(1000L, "Line B", agent = "v2"),
            LyricLine(2000L, "Line C", agent = "v3"),
        )
        assertEquals(listOf(TextAlign.Start, TextAlign.End, TextAlign.Center), resolveSingerAlignments(trio))

        // Critical edge case: Apple Music TTML group vocal `v1000` appears BEFORE `v2`
        val groupBeforeV2 = listOf(
            LyricLine(0L, "Everybody sing", agent = "v1000"),
            LyricLine(1000L, "First singer", agent = "v1"),
            LyricLine(2000L, "Second singer", agent = "v2"),
        )
        assertEquals(
            listOf(TextAlign.Center, TextAlign.Start, TextAlign.End),
            resolveSingerAlignments(groupBeforeV2)
        )

        // Custom names (non-vN) still map 1st->Start, 2nd->End, 3rd->Center
        val customAgents = listOf(
            LyricLine(0L, "One", agent = "alice"),
            LyricLine(1000L, "Two", agent = "bob"),
            LyricLine(2000L, "Three", agent = "carol"),
        )
        assertEquals(
            listOf(TextAlign.Start, TextAlign.End, TextAlign.Center),
            resolveSingerAlignments(customAgents)
        )

        // RTL line aligns End
        val rtl = listOf(LyricLine(0L, "مرحبا بالعالم"))
        assertEquals(listOf(TextAlign.End), resolveSingerAlignments(rtl))
    }

    @Test
    fun timeline_sameTimestampAlwaysProducesIdenticalFrame_independentOfCallOrder() {
        val lines = listOf(
            LyricLine(0L, "First line"),
            LyricLine(2000L, "Second line"),
            LyricLine(4000L, "Third line"),
            LyricLine(6000L, "Fourth line"),
        )
        val tops = floatArrayOf(0f, 120f, 240f, 360f)
        val timeline = LyricsMotionTimeline(lines)

        val scrollA = timeline.scrollOffsetPxAt(2350L, tops, 72f, 500f)
        val stateA = FloatArray(3)
        timeline.evaluateLineStateAt(1, 2350L, stateA)

        // Jump far forward and back, then query the exact same timestamp
        timeline.scrollOffsetPxAt(5900L, tops, 72f, 500f)
        timeline.scrollOffsetPxAt(100L, tops, 72f, 500f)
        val scrollB = timeline.scrollOffsetPxAt(2350L, tops, 72f, 500f)
        val stateB = FloatArray(3)
        timeline.evaluateLineStateAt(1, 2350L, stateB)

        assertEquals(scrollA, scrollB, 0.0001f)
        assertEquals(stateA[0], stateB[0], 0.0001f)
        assertEquals(stateA[1], stateB[1], 0.0001f)
        assertEquals(stateA[2], stateB[2], 0.0001f)
    }

    @Test
    fun fastRap_interruptedTransitionsContinueSmoothlyWithoutJump() {
        // Lines change every 250ms — much faster than 780ms scroll and 600ms transition
        val rapLines = List(8) { idx ->
            LyricLine(startTimeMs = idx * 250L, content = "Bar $idx fast flow")
        }
        val tops = FloatArray(rapLines.size) { it * 110f }
        val timeline = LyricsMotionTimeline(rapLines)

        val justBefore = timeline.scrollOffsetPxAt(499L, tops, 72f, 1200f)
        val atBoundary = timeline.scrollOffsetPxAt(500L, tops, 72f, 1200f)
        val justAfter = timeline.scrollOffsetPxAt(501L, tops, 72f, 1200f)

        assertTrue("Scroll jumped before boundary: $justBefore -> $atBoundary", abs(atBoundary - justBefore) < 2.0f)
        assertTrue("Scroll jumped after boundary: $atBoundary -> $justAfter", abs(justAfter - atBoundary) < 2.0f)

        val sBefore = FloatArray(3)
        val sAfter = FloatArray(3)
        timeline.evaluateLineStateAt(2, 499L, sBefore)
        timeline.evaluateLineStateAt(2, 501L, sAfter)
        assertTrue("Alpha jumped: ${sBefore[0]} -> ${sAfter[0]}", abs(sAfter[0] - sBefore[0]) < 0.03f)
        assertTrue("Scale jumped: ${sBefore[1]} -> ${sAfter[1]}", abs(sAfter[1] - sBefore[1]) < 0.02f)
        assertTrue("Blur jumped: ${sBefore[2]} -> ${sAfter[2]}", abs(sAfter[2] - sBefore[2]) < 0.15f)
    }

    @Test
    fun bgVocalProgress_matchesNativeLeadInAndTailOutWindows() {
        val line = LyricLine(1000L, "Main", backgroundContent = "(ooh)")
        val timeline = LyricsMotionTimeline(listOf(line))
        // Lead-in starts at bgStart - 400ms
        assertEquals(0f, timeline.bgVocalProgressAt(1599L, 2000L, 4000L, isStandalone = false), 0.0001f)
        val entering = timeline.bgVocalProgressAt(1730L, 2000L, 4000L, isStandalone = false)
        assertTrue(entering > 0f && entering < 1f)
        assertEquals(1f, timeline.bgVocalProgressAt(2500L, 2000L, 4000L, isStandalone = false), 0.0001f)
        // Tail-out starts at bgEnd + 400ms, finishes after +200ms exit
        val exiting = timeline.bgVocalProgressAt(4500L, 2000L, 4000L, isStandalone = false)
        assertTrue(exiting > 0f && exiting < 1f)
        assertEquals(0f, timeline.bgVocalProgressAt(4650L, 2000L, 4000L, isStandalone = false), 0.0001f)
    }
}
