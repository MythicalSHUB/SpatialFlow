package com.codetrio.spatialflow.ui.player.share.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareVideoBackgroundPolicyTest {

    @Test
    fun kawaseBlurParams_disabledAtZero_andMonotonicBoundedOffsets() {
        val off = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(0f)
        assertFalse(off.enabled)
        assertEquals(0f, off.offset1, 0.0001f)

        val low = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(0.15f)
        assertTrue(low.enabled)
        assertFalse(low.useLevel3)
        assertTrue(low.offset1 in 0.15f..1.65f)

        val mid = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(0.50f)
        assertTrue(mid.useLevel3)
        assertFalse(mid.useExtraLevel3Pass)
        assertTrue(mid.offset1 > low.offset1)
        assertTrue(mid.offset2 in 0f..1.65f)

        val full = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(1.0f)
        assertTrue(full.useLevel3)
        assertTrue(full.useExtraLevel3Pass)
        // Strict bilinear-overlap cap guarantees zero box/comb artifacts at max blur
        assertTrue(full.offset1 <= 1.65f)
        assertTrue(full.offset2 <= 1.65f)
        assertTrue(full.offset3 <= 1.65f)
        assertTrue(full.offset2 >= mid.offset2)
    }

    @Test
    fun resolveShareBackdropSource_onlyCanvasOrFluid_honorsOverrides() {
        assertEquals(
            ShareBackdropSource.CANVAS,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                hasCanvas = true,
                forcedSource = null,
            )
        )
        assertEquals(
            ShareBackdropSource.FLUID,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                hasCanvas = true,
                forcedSource = ShareBackdropSource.FLUID,
            )
        )
        assertEquals(
            ShareBackdropSource.FLUID,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = true,
                hasCanvas = false,
                forcedSource = ShareBackdropSource.CANVAS,
            )
        )
        assertEquals(
            ShareBackdropSource.FLUID,
            ShareVideoBackgroundPolicy.resolveShareBackdropSource(
                isFluidTheme = false,
                hasCanvas = true,
                forcedSource = ShareBackdropSource.CANVAS,
            )
        )
    }
}
