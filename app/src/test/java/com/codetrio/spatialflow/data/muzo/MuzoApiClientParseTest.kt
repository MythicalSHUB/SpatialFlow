package com.codetrio.spatialflow.data.muzo

import org.junit.Assert.assertEquals
import org.junit.Test

class MuzoApiClientParseTest {

    @Test
    fun collectMediaUrls_deduplicatesPreservesOrderAndDropsBlanks() {
        val cdns = listOf(
            "https://cdn1.example/muzo/cnd/mp4/canvas/R-hYM3BqTbA?exp=123&sig=abc",
            "https://cdn2.example/muzo/cnd/mp4/canvas/R-hYM3BqTbA?exp=123&sig=abc",
            ""
        )
        val merged = MuzoApiClient.collectMediaUrls(
            primary = emptyList(),
            secondary = cdns,
            singleFallback = "https://cdn1.example/muzo/cnd/mp4/canvas/R-hYM3BqTbA?exp=123&sig=abc"
        )
        assertEquals(2, merged.size)
        assertEquals("https://cdn2.example/muzo/cnd/mp4/canvas/R-hYM3BqTbA?exp=123&sig=abc", merged[1])
    }

    @Test
    fun models_useCurrentFreeTierDefaultsAndTrueLosslessLabel() {
        assertEquals(100, MuzoUserAccount().dailyLimit)
        assertEquals(100, MuzoUserUsage().dailyLimit)
        assertEquals(100, MuzoUserProfile().dailyLimit)
        assertEquals(100, MuzoPromoCheckResult().dailyLimit)
        assertEquals("True Lossless FLAC", MuzoStreamPref.LOSSLESS_FLAC.label)
        assertEquals(null, MuzoApiClient.parseJsonSafely("<html>502</html>"))
    }
}
