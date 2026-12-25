package com.pardeepshyoran.vimusic.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class ResolvedStreamCacheTest {

    @Test
    fun `parseExpireEpochMs extracts expire query param`() {
        val url = "https://rr1---sn.googlevideo.com/videoplayback?itag=140&expire=1760000000&sparams=expire"
        assertEquals(1_760_000_000_000L, ResolvedStreamCache.parseExpireEpochMs(url))
    }

    @Test
    fun `parseExpireEpochMs returns null when missing or invalid`() {
        assertNull(ResolvedStreamCache.parseExpireEpochMs("https://rr1.googlevideo.com/videoplayback?itag=140"))
        assertNull(ResolvedStreamCache.parseExpireEpochMs("https://rr1.googlevideo.com/videoplayback?expire=abc"))
        assertNull(ResolvedStreamCache.parseExpireEpochMs(null))
    }

    @Test
    fun `computeExpiryMs applies safety margin and clamps ttl`() {
        val nowMs = 1_700_000_000_000L

        // No expire param -> default 30 minutes
        assertEquals(
            nowMs + TimeUnit.MINUTES.toMillis(30),
            ResolvedStreamCache.computeExpiryMs("https://rr1.googlevideo.com/videoplayback?itag=140", nowMs),
        )

        // 20 min ahead -> 15 min after 5 min safety margin
        val twentyMinEpochSec = (nowMs + TimeUnit.MINUTES.toMillis(20)) / 1_000L
        assertEquals(
            nowMs + TimeUnit.MINUTES.toMillis(15),
            ResolvedStreamCache.computeExpiryMs(
                "https://rr1.googlevideo.com/videoplayback?expire=$twentyMinEpochSec",
                nowMs,
            ),
        )

        // 6 hours ahead -> capped at 90 minutes
        val sixHoursEpochSec = (nowMs + TimeUnit.HOURS.toMillis(6)) / 1_000L
        assertEquals(
            nowMs + TimeUnit.MINUTES.toMillis(90),
            ResolvedStreamCache.computeExpiryMs(
                "https://rr1.googlevideo.com/videoplayback?expire=$sixHoursEpochSec",
                nowMs,
            ),
        )
    }
}
