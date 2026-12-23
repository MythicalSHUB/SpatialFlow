package com.codetrio.spatialflow.ui.player.share.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareVideoBackgroundPolicyTest {

    @Test
    fun acceptsMatchingDurationWithinTolerance() {
        val result = ShareVideoBackgroundPolicy.evaluate(
            clipStartMs = 30_000L,
            clipEndMs = 45_000L,
            songDurationMs = 200_000L,
            videoDurationMs = 202_500L,
            syncOffsetMs = 0L,
        )
        assertEquals(ShareVideoBackgroundPolicy.Decision.Accepted(0L), result)
    }

    @Test
    fun rejectsMusicVideoLengthMismatch_withExplanation_andAllowsManualOffset() {
        val rejected = ShareVideoBackgroundPolicy.evaluate(
            clipStartMs = 30_000L,
            clipEndMs = 45_000L,
            songDurationMs = 180_000L,
            videoDurationMs = 225_000L, // 45s intro
            syncOffsetMs = 0L,
            userForcedOffset = false,
        )
        assertTrue(rejected is ShareVideoBackgroundPolicy.Decision.Rejected)
        val r = rejected as ShareVideoBackgroundPolicy.Decision.Rejected
        assertEquals(ShareVideoBackgroundPolicy.VideoRejectReason.LENGTH_MISMATCH, r.reason)
        assertTrue(r.canForceWithOffset)
        assertTrue(r.message.contains("45.0s longer"))

        // User shifts +45s (within ±60s) and opts to use video
        val accepted = ShareVideoBackgroundPolicy.evaluate(
            clipStartMs = 30_000L,
            clipEndMs = 45_000L,
            songDurationMs = 180_000L,
            videoDurationMs = 225_000L,
            syncOffsetMs = 45_000L,
            userForcedOffset = true,
        )
        assertEquals(ShareVideoBackgroundPolicy.Decision.Accepted(45_000L), accepted)
    }

    @Test
    fun rejectsWhenClipEndPlusOffsetExceedsVideoDuration() {
        val rejected = ShareVideoBackgroundPolicy.evaluate(
            clipStartMs = 100_000L,
            clipEndMs = 115_000L,
            songDurationMs = 120_000L,
            videoDurationMs = 120_000L,
            syncOffsetMs = 10_000L, // 115s + 10s = 125s > 120s
            userForcedOffset = true,
        )
        assertTrue(rejected is ShareVideoBackgroundPolicy.Decision.Rejected)
        assertEquals(
            ShareVideoBackgroundPolicy.VideoRejectReason.TOO_SHORT_FOR_CLIP,
            (rejected as ShareVideoBackgroundPolicy.Decision.Rejected).reason
        )
    }

    @Test
    fun rejectsWhenClipStartPlusOffsetIsNegative() {
        val rejected = ShareVideoBackgroundPolicy.evaluate(
            clipStartMs = 5_000L,
            clipEndMs = 15_000L,
            songDurationMs = 120_000L,
            videoDurationMs = 120_000L,
            syncOffsetMs = -10_000L,
            userForcedOffset = true,
        )
        assertTrue(rejected is ShareVideoBackgroundPolicy.Decision.Rejected)
        assertEquals(
            ShareVideoBackgroundPolicy.VideoRejectReason.START_BEFORE_ZERO,
            (rejected as ShareVideoBackgroundPolicy.Decision.Rejected).reason
        )
    }

    @Test
    fun clampOffset_supportsFullPlusMinus60Seconds() {
        assertEquals(-60_000L, ShareVideoBackgroundPolicy.clampOffset(-90_000L))
        assertEquals(60_000L, ShareVideoBackgroundPolicy.clampOffset(90_000L))
        assertEquals(42_500L, ShareVideoBackgroundPolicy.clampOffset(42_500L))
    }
}
