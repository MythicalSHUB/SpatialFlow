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

        // Analytical spring state expands smoothly from 0 -> ~1 (with slight LowBouncy overshoot)
        // and chains cleanly into NoBouncy collapse if a short BG vocal exits mid-enter.
        val state = FloatArray(2)
        timeline.bgVocalStateAt(1599L, 2000L, 4000L, isStandalone = false, out = state)
        assertEquals(0f, state[0], 0.0001f)
        assertEquals(0f, state[1], 0.0001f)

        timeline.bgVocalStateAt(1730L, 2000L, 4000L, isStandalone = false, out = state)
        assertTrue("Expected smooth enter fade, got ${state[0]}", state[0] in 0.05f..0.95f)
        assertTrue("Expected smooth enter expand, got ${state[1]}", state[1] in 0.05f..1.06f)

        val beforeHide = FloatArray(2)
        val atHide = FloatArray(2)
        // Short BG vocal: hideStart (1700ms) happens mid-enter (100ms after showStart=1600ms)
        timeline.bgVocalStateAt(1699L, 2000L, 1300L, isStandalone = false, out = beforeHide)
        timeline.bgVocalStateAt(1700L, 2000L, 1300L, isStandalone = false, out = atHide)
        assertTrue("Short BG fade jumped at hideStart", abs(atHide[0] - beforeHide[0]) < 0.05f)
        assertTrue("Short BG height jumped at hideStart", abs(atHide[1] - beforeHide[1]) < 0.05f)
    }

    @Test
    fun staggerLag_startsAtZero_trailsSmoothly_andDecaysToZero_deterministically() {
        val lines = List(6) { idx ->
            LyricLine(startTimeMs = idx * 2500L, content = "Line $idx")
        }
        val tops = FloatArray(lines.size) { it * 140f }
        val timeline = LyricsMotionTimeline(lines)

        // Strictly 0f at event boundary ageMs = 0 (no downward frame-0 teleport)
        assertEquals(0f, timeline.staggerLagPxAt(2500L, rowIndex = 2, tops, 72f, 1200f), 0.0001f)

        // Just after transition starts (2ms), lag is tiny and continuous
        val early = timeline.staggerLagPxAt(2502L, rowIndex = 2, tops, 72f, 1200f)
        assertTrue("Expected continuous small early lag, got $early", early >= 0f && early < 5f)

        // Mid-scroll row below anchor trails positively (held back below resting slot)
        val mid = timeline.staggerLagPxAt(2620L, rowIndex = 2, tops, 72f, 1200f)
        assertTrue("Expected positive trailing lag mid-scroll, got $mid", mid > 5f)

        // Further row lags more / longer than nearer row
        val midFar = timeline.staggerLagPxAt(2850L, rowIndex = 4, tops, 72f, 1200f)
        val midNear = timeline.staggerLagPxAt(2850L, rowIndex = 2, tops, 72f, 1200f)
        assertTrue("Expected farther row ($midFar) to trail longer than nearer row ($midNear)", midFar >= midNear)

        // Determinism: calling again after jumping timestamps returns exact same lag
        timeline.staggerLagPxAt(9000L, rowIndex = 4, tops, 72f, 1200f)
        assertEquals(mid, timeline.staggerLagPxAt(2620L, rowIndex = 2, tops, 72f, 1200f), 0.0001f)

        // Fully settled well after 780ms scroll
        assertEquals(0f, timeline.staggerLagPxAt(4800L, rowIndex = 2, tops, 72f, 1200f), 0.0001f)

        // Overlapping rapid-rap transitions stay bounded with zero discontinuity jump
        val rapLines = List(8) { idx -> LyricLine(idx * 250L, "Bar $idx") }
        val rapTops = FloatArray(rapLines.size) { it * 110f }
        val rapTimeline = LyricsMotionTimeline(rapLines)
        val before = rapTimeline.staggerLagPxAt(499L, rowIndex = 5, rapTops, 72f, 1200f)
        val after = rapTimeline.staggerLagPxAt(501L, rowIndex = 5, rapTops, 72f, 1200f)
        assertTrue("Rap stagger jumped across boundary: $before -> $after", abs(after - before) < 8f)
    }
}
