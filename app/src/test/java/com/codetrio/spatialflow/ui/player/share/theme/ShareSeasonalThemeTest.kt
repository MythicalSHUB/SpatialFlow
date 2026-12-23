package com.codetrio.spatialflow.ui.player.share.theme

import com.codetrio.spatialflow.ui.player.LyricsShareTheme
import com.codetrio.spatialflow.ui.player.computeUnboundedLineTops
import com.codetrio.spatialflow.ui.player.shouldUseTransparentVideoRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ShareSeasonalThemeTest {

    private fun calendarFor(year: Int, month1Based: Int, day: Int): Calendar =
        Calendar.getInstance().apply {
            clear()
            set(year, month1Based - 1, day, 12, 0, 0)
        }

    @Test
    fun christmasWindow_wrapsAcrossYearBoundary_dec1ToJan6() {
        val window = ShareSeasonalTheme.CHRISTMAS_DATE_WINDOW
        assertFalse(window.isActiveOn(calendarFor(2026, 11, 30)))
        assertTrue(window.isActiveOn(calendarFor(2026, 12, 1)))
        assertTrue(window.isActiveOn(calendarFor(2026, 12, 23)))
        assertTrue(window.isActiveOn(calendarFor(2026, 12, 31)))
        assertTrue(window.isActiveOn(calendarFor(2027, 1, 1)))
        assertTrue(window.isActiveOn(calendarFor(2027, 1, 6)))
        assertFalse(window.isActiveOn(calendarFor(2027, 1, 7)))
        assertFalse(window.isActiveOn(calendarFor(2027, 7, 15)))
    }

    @Test
    fun nonWrappingWindow_worksForFutureThemesLikeValentines() {
        val valentines = SeasonalDateWindow(startMonth = 2, startDay = 1, endMonth = 2, endDay = 15)
        assertFalse(valentines.isActiveOn(calendarFor(2027, 1, 31)))
        assertTrue(valentines.isActiveOn(calendarFor(2027, 2, 1)))
        assertTrue(valentines.isActiveOn(calendarFor(2027, 2, 14)))
        assertTrue(valentines.isActiveOn(calendarFor(2027, 2, 15)))
        assertFalse(valentines.isActiveOn(calendarFor(2027, 2, 16)))
    }

    @Test
    fun availableThemes_includesChristmasOnlyInsideWindow() {
        assertTrue(ShareSeasonalTheme.availableThemes(calendarFor(2026, 12, 23)).contains(ShareSeasonalTheme.Christmas))
        assertTrue(ShareSeasonalTheme.availableThemes(calendarFor(2027, 1, 6)).contains(ShareSeasonalTheme.Christmas))
        assertFalse(ShareSeasonalTheme.availableThemes(calendarFor(2027, 1, 7)).contains(ShareSeasonalTheme.Christmas))
        assertEquals(ShareSeasonalTheme.None, ShareSeasonalTheme.fromId("unknown_theme"))
    }

    @Test
    fun christmasFluid_stronglyDimsCover_soRedGreenGoldShowClearly() {
        val palette = ShareSeasonalTheme.Christmas.fluidPalette!!
        assertTrue(palette.coverMix < 0.5f)
        assertTrue(palette.coverDim < 0.6f)
        assertTrue(ShareSeasonalTheme.Christmas.snowBackStrength > ShareSeasonalTheme.Christmas.snowFrontStrength)
        assertTrue(ShareSeasonalTheme.Christmas.snowFrontStrength <= 0.4f)
    }

    @Test
    fun greetingFadeAlpha_hidesWhenBlank_andRampsSmoothlyAtClipEnd() {
        val endMs = 15_000L
        assertEquals(0f, ShareSeasonalTheme.greetingFadeAlpha(14_900L, endMs, 2.8f, ""), 0.0001f)
        assertEquals(0f, ShareSeasonalTheme.greetingFadeAlpha(14_900L, endMs, 2.8f, "   "), 0.0001f)
        assertEquals(0f, ShareSeasonalTheme.greetingFadeAlpha(10_000L, endMs, 2.8f, "Merry Christmas!"), 0.0001f)
        val mid = ShareSeasonalTheme.greetingFadeAlpha(13_100L, endMs, 2.8f, "Merry Christmas!")
        assertTrue("Expected mid fade in (0, 1), got $mid", mid > 0f && mid < 1f)
        assertEquals(1f, ShareSeasonalTheme.greetingFadeAlpha(endMs, endMs, 2.8f, "Merry Christmas!"), 0.0001f)
    }

    @Test
    fun transparentVideoRoot_enabledForGlFluidAndVideo_disabledForStatic() {
        assertTrue(shouldUseTransparentVideoRoot(transparentBackground = false, renderBackgroundInGl = true, theme = LyricsShareTheme.FLUID))
        assertTrue(shouldUseTransparentVideoRoot(transparentBackground = true, renderBackgroundInGl = true, theme = LyricsShareTheme.FLUID))
        assertTrue(shouldUseTransparentVideoRoot(transparentBackground = true, renderBackgroundInGl = false, theme = LyricsShareTheme.FLUID))
        assertFalse(shouldUseTransparentVideoRoot(transparentBackground = false, renderBackgroundInGl = false, theme = LyricsShareTheme.FLUID))
        assertFalse(shouldUseTransparentVideoRoot(transparentBackground = false, renderBackgroundInGl = true, theme = LyricsShareTheme.STATIC))
    }

    @Test
    fun computeUnboundedLineTops_keepsAllTwelveLinesStrictlyIncreasing_withTailSpacer() {
        val heights = IntArray(12) { 120 }
        val tops = FloatArray(12)
        val total = computeUnboundedLineTops(
            heightsPx = heights,
            activeIndex = 3,
            spacerOtherPx = 18f,
            spacerAdjacentPx = 24f,
            tailSpacerPx = 900f,
            outTopsPx = tops,
        )
        for (i in 1 until tops.size) {
            assertTrue("Expected line $i (${tops[i]}) below line ${i - 1} (${tops[i - 1]})", tops[i] > tops[i - 1])
        }
        // Adjacent rows (index 2 and 3) get spacerAdjacentPx = 24f
        assertEquals(24f, (tops[3] - tops[2]) - heights[2], 0.001f)
        assertEquals(24f, (tops[4] - tops[3]) - heights[3], 0.001f)
        // Non-adjacent row gets spacerOtherPx = 18f
        assertEquals(18f, (tops[1] - tops[0]) - heights[0], 0.001f)
        // Total height includes tail spacer past the last line
        assertTrue(total > tops.last() + heights.last() + 800f)
    }

    @Test
    fun computeUnboundedLineTops_headSpacerOffsetsFirstLineBelowTopFade() {
        val heights = IntArray(6) { 100 }
        val tops = FloatArray(6)
        computeUnboundedLineTops(
            heightsPx = heights,
            activeIndex = 0,
            spacerOtherPx = 18f,
            spacerAdjacentPx = 24f,
            tailSpacerPx = 900f,
            outTopsPx = tops,
            headSpacerPx = 120f,
        )
        assertEquals(120f, tops[0], 0.001f)
        assertEquals(244f, tops[1], 0.001f)
    }

    @Test
    fun backdropPriority_prefersYtWhenActive_elseCanvas_elseRealMv_elseFluid() {
        // Active YouTube video mode wins over Canvas
        assertEquals(
            ShareBackdropSource.YOUTUBE_VIDEO,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                isVideoModeActive = true,
                hasCanvas = true,
                isRealMusicVideo = false,
                hasVideoId = true,
            )
        )
        // Normal audio mode: Canvas beats static/non-active YT video
        assertEquals(
            ShareBackdropSource.CANVAS,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                isVideoModeActive = false,
                hasCanvas = true,
                isRealMusicVideo = true,
                hasVideoId = true,
            )
        )
        // No Canvas, real music video (OMV/UGC): use YouTube video
        assertEquals(
            ShareBackdropSource.YOUTUBE_VIDEO,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                isVideoModeActive = false,
                hasCanvas = false,
                isRealMusicVideo = true,
                hasVideoId = true,
            )
        )
        // No Canvas, audio-only ATV track (isRealMusicVideo = false): use Fluid
        assertEquals(
            ShareBackdropSource.FLUID,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                isVideoModeActive = false,
                hasCanvas = false,
                isRealMusicVideo = false,
                hasVideoId = true,
            )
        )
    }

    @Test
    fun isHlsCanvasUrl_detectsM3u8AndHls_butNotMp4() {
        assertTrue(ShareVideoBackgroundPolicy.isHlsCanvasUrl("https://cdn.example.com/canvas/index.m3u8"))
        assertTrue(ShareVideoBackgroundPolicy.isHlsCanvasUrl("https://cdn.example.com/hls/track123"))
        assertTrue(ShareVideoBackgroundPolicy.isHlsCanvasUrl("https://cdn.example.com/video?format=m3u8"))
        assertFalse(ShareVideoBackgroundPolicy.isHlsCanvasUrl("https://canvaz.scdn.co/upload/abc/video.mp4"))
    }
}
