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

        val low = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(0.20f)
        assertTrue(low.enabled)
        assertTrue(low.useLevel3)
        assertFalse(low.useLevel4)
        assertTrue(low.offset1 in 0.25f..2.0f)

        val mid = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(0.60f)
        assertTrue(mid.useLevel4)
        assertTrue(mid.extraBounce1Offset > 0f)
        assertEquals(0f, mid.extraBounce2Offset, 0.0001f)
        assertTrue(mid.offset1 > low.offset1)

        val full = ShareVideoBackgroundPolicy.kawaseBlurParamsForStrength(1.0f)
        assertTrue(full.useLevel4)
        assertTrue(full.extraBounce1Offset > 0f)
        assertTrue(full.extraBounce2Offset > 0f)
        assertTrue(full.extraBounce3Offset > 0f)
        // Strict bilinear-overlap cap guarantees zero box/comb artifacts at max blur
        assertTrue(full.offset1 <= 2.0f)
        assertTrue(full.offset2 <= 2.0f)
        assertTrue(full.offset3 <= 2.0f)
        assertTrue(full.extraBounce3Offset <= 2.0f)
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
