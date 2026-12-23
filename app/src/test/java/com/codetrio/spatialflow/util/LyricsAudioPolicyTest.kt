package com.codetrio.spatialflow.util

import androidx.media3.transformer.ExportException
import com.codetrio.spatialflow.ui.player.share.theme.SeasonalShadersGlsl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsAudioPolicyTest {

    @Test
    fun audioErrors_retryOnceWithFreshStream_thenFailExplicitly_neverSilent() {
        assertEquals(
            LyricsVideoExporter.AudioErrorAction.RETRY_WITH_FRESH_STREAM,
            LyricsVideoExporter.AudioExportPolicy.decideAction(
                isAudioError = true,
                hasOnlineVideoId = true,
                alreadyRefreshedAudio = false
            )
        )
        assertEquals(
            LyricsVideoExporter.AudioErrorAction.FAIL_WITH_AUDIO_ERROR,
            LyricsVideoExporter.AudioExportPolicy.decideAction(
                isAudioError = true,
                hasOnlineVideoId = true,
                alreadyRefreshedAudio = true
            )
        )
        assertEquals(
            LyricsVideoExporter.AudioErrorAction.FAIL_WITH_AUDIO_ERROR,
            LyricsVideoExporter.AudioExportPolicy.decideAction(
                isAudioError = true,
                hasOnlineVideoId = false,
                alreadyRefreshedAudio = false
            )
        )
        assertEquals(
            LyricsVideoExporter.AudioErrorAction.NONE,
            LyricsVideoExporter.AudioExportPolicy.decideAction(
                isAudioError = false,
                hasOnlineVideoId = true,
                alreadyRefreshedAudio = false
            )
        )
    }

    @Test
    fun audioErrorCodes_includeDecodeAndIoFailures() {
        assertTrue(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(ExportException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(ExportException.ERROR_CODE_DECODING_FAILED))
        assertTrue(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(ExportException.ERROR_CODE_AUDIO_PROCESSING_FAILED))
        assertTrue(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(ExportException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertTrue(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(ExportException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(ExportException.ERROR_CODE_ENCODER_INIT_FAILED))
        assertFalse(LyricsVideoExporter.AudioExportPolicy.isAudioErrorCode(null))
    }

    @Test
    fun clipRelativeTimeSec_isZeroAtClipStart_andMonotonicAcrossLongClips() {
        val clipStartMs = 123_456L
        assertEquals(0f, SeasonalShadersGlsl.clipRelativeTimeSec(clipStartMs, clipStartMs), 0.0001f)
        assertEquals(0f, SeasonalShadersGlsl.clipRelativeTimeSec(clipStartMs - 500L, clipStartMs), 0.0001f)

        val t21 = SeasonalShadersGlsl.clipRelativeTimeSec(clipStartMs + 21_999L, clipStartMs)
        val t22 = SeasonalShadersGlsl.clipRelativeTimeSec(clipStartMs + 22_000L, clipStartMs)
        val t60 = SeasonalShadersGlsl.clipRelativeTimeSec(clipStartMs + 60_000L, clipStartMs)
        val t61 = SeasonalShadersGlsl.clipRelativeTimeSec(clipStartMs + 61_000L, clipStartMs)

        // No 22s or 60s wrap-around jump
        assertTrue(t22 > t21 && (t22 - t21) < 0.01f)
        assertTrue(t61 > t60 && (t61 - t60) < 1.01f)
        assertEquals(60f, t60, 0.0001f)
    }
}
