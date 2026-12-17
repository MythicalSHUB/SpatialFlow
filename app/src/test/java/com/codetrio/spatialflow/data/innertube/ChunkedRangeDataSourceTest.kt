package com.codetrio.spatialflow.data.innertube

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkedRangeDataSourceTest {

    @Test
    fun resolveChunkSize_matchesInnerTubeClientAndLosslessCdnRules() {
        assertEquals(
            ChunkedRangeDataSource.VR_TV_CHUNK_SIZE,
            ChunkedRangeDataSource.resolveChunkSize(
                host = "rr3---sn-a5mekn6k.googlevideo.com",
                clientParam = "ANDROID_VR",
                defaultChunkBytes = ChunkedRangeDataSource.DEFAULT_CHUNK_SIZE
            )
        )
        assertEquals(
            ChunkedRangeDataSource.VR_TV_CHUNK_SIZE,
            ChunkedRangeDataSource.resolveChunkSize(
                host = "rr1---sn-h5qzened.googlevideo.com",
                clientParam = "TVHTML5_SIMPLY",
                defaultChunkBytes = ChunkedRangeDataSource.DEFAULT_CHUNK_SIZE
            )
        )
        assertEquals(
            ChunkedRangeDataSource.DEFAULT_CHUNK_SIZE,
            ChunkedRangeDataSource.resolveChunkSize(
                host = "rr1---sn-h5qzened.googlevideo.com",
                clientParam = "WEB_REMIX",
                defaultChunkBytes = ChunkedRangeDataSource.DEFAULT_CHUNK_SIZE
            )
        )
        assertEquals(
            ChunkedRangeDataSource.LARGE_CDN_CHUNK_SIZE,
            ChunkedRangeDataSource.resolveChunkSize(
                host = "sp-pr-cf.audio.tidal.com",
                clientParam = null,
                defaultChunkBytes = ChunkedRangeDataSource.DEFAULT_CHUNK_SIZE
            )
        )
    }

    @Test
    fun parseTotalFromHeaders_extractsTotalAcrossCaseAndFormats() {
        assertEquals(
            3456789L,
            ChunkedRangeDataSource.parseTotalFromHeaders(
                mapOf("Content-Range" to listOf("bytes 0-524287/3456789"))
            )
        )
        assertEquals(
            12345L,
            ChunkedRangeDataSource.parseTotalFromHeaders(
                mapOf("content-range" to listOf("bytes */12345"))
            )
        )
        assertNull(
            ChunkedRangeDataSource.parseTotalFromHeaders(
                mapOf("Content-Range" to listOf("bytes 0-100/*"))
            )
        )
        assertNull(ChunkedRangeDataSource.parseTotalFromHeaders(emptyMap()))
    }

    @Test
    fun computeKnownEnd_prefersTighterBoundAndHandlesUnset() {
        val unset = C.LENGTH_UNSET.toLong()
        assertEquals(1500L, ChunkedRangeDataSource.computeKnownEnd(500L, 1000L, 2000L))
        assertEquals(1200L, ChunkedRangeDataSource.computeKnownEnd(500L, 1000L, 1200L))
        assertEquals(2000L, ChunkedRangeDataSource.computeKnownEnd(500L, unset, 2000L))
        assertNull(ChunkedRangeDataSource.computeKnownEnd(500L, unset, null))
    }

    @Test
    fun shouldRetryAfterPrematureEof_retriesOnceOnlyWhenBytesRemain() {
        assertTrue(ChunkedRangeDataSource.shouldRetryAfterPrematureEof(bytesRemaining = 1024L, alreadyRetried = false))
        assertTrue(ChunkedRangeDataSource.shouldRetryAfterPrematureEof(bytesRemaining = C.LENGTH_UNSET.toLong(), alreadyRetried = false))
        assertFalse(ChunkedRangeDataSource.shouldRetryAfterPrematureEof(bytesRemaining = 1024L, alreadyRetried = true))
        assertFalse(ChunkedRangeDataSource.shouldRetryAfterPrematureEof(bytesRemaining = 0L, alreadyRetried = false))
    }

    @Test
    fun resolveChunkSize_preservesSmaller256KbVideoChunksOnGoogleVideo() {
        val videoChunkBytes = 256 * 1024L
        assertEquals(
            videoChunkBytes,
            ChunkedRangeDataSource.resolveChunkSize(
                host = "rr2---sn-a5mekn6k.googlevideo.com",
                clientParam = "ANDROID_VR",
                defaultChunkBytes = videoChunkBytes
            )
        )
        assertEquals(
            videoChunkBytes,
            ChunkedRangeDataSource.resolveChunkSize(
                host = "rr2---sn-a5mekn6k.googlevideo.com",
                clientParam = "WEB",
                defaultChunkBytes = videoChunkBytes
            )
        )
    }

    @Test
    fun isSameStreamShape_rejectsContainerOrLengthMismatchesOnMidStreamRefresh() {
        assertTrue(ChunkedRangeDataSource.isSameStreamShape("251", "4500123", "251", "4500123"))
        assertTrue(ChunkedRangeDataSource.isSameStreamShape("251", null, "251", "4500123"))
        assertFalse(ChunkedRangeDataSource.isSameStreamShape("251", "4500123", "140", "4500123"))
        assertFalse(ChunkedRangeDataSource.isSameStreamShape("251", "4500123", "251", "4500999"))
    }
}
