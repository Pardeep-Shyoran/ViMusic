package com.pardeepshyoran.vimusic.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeChunkedDownloaderTest {

    @Test
    fun `planMissingRanges returns full chunked range when cache is empty`() {
        val result = planMissingRanges(
            totalLength = 2_500L,
            cachedRanges = emptyList(),
            chunkSize = 1_000L,
        )
        assertEquals(
            listOf(0L..999L, 1_000L..1_999L, 2_000L..2_499L),
            result,
        )
    }

    @Test
    fun `planMissingRanges returns empty list when fully cached`() {
        val result = planMissingRanges(
            totalLength = 2_000L,
            cachedRanges = listOf(0L..999L, 1_000L..1_999L),
            chunkSize = 500L,
        )
        assertEquals(emptyList<LongRange>(), result)
    }

    @Test
    fun `planMissingRanges skips merged overlapping cached spans`() {
        val result = planMissingRanges(
            totalLength = 3_000L,
            cachedRanges = listOf(500L..1_200L, 1_000L..1_799L, 2_900L..5_000L),
            chunkSize = 1_000L,
        )
        assertEquals(
            listOf(0L..499L, 1_800L..2_799L, 2_800L..2_899L),
            result,
        )
    }

    @Test
    fun `planMissingRanges handles exact chunk boundary`() {
        val result = planMissingRanges(
            totalLength = 2_048L,
            cachedRanges = emptyList(),
            chunkSize = 1_024L,
        )
        assertEquals(listOf(0L..1_023L, 1_024L..2_047L), result)
    }

    @Test
    fun `parseTotalLengthFromContentRange parses valid header and rejects wildcard`() {
        assertEquals(4_123_456L, parseTotalLengthFromContentRange("bytes 0-1023/4123456"))
        assertEquals(10L, parseTotalLengthFromContentRange("bytes 0-9/10"))
        assertNull(parseTotalLengthFromContentRange("bytes 0-9/*"))
        assertNull(parseTotalLengthFromContentRange(null))
        assertNull(parseTotalLengthFromContentRange("invalid"))
    }
}
