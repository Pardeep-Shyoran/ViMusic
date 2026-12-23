import com.pardeepshyoran.lrclib.LrcLib
import com.pardeepshyoran.lrclib.models.Track
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibTest {

    @Test
    fun `cleanQuery strips featured artists and video noise`() {
        assertEquals("Song Title", LrcLib.cleanQuery("Song Title (feat. Guest)"))
        assertEquals("Song Title", LrcLib.cleanQuery("Song Title [ft. Someone]"))
        assertEquals("Song Title", LrcLib.cleanQuery("Song Title (Official Music Video)"))
        assertEquals("Song Title", LrcLib.cleanQuery("Song Title [Official Audio]"))
        assertEquals("Song Title", LrcLib.cleanQuery("Song Title (Remastered 2021)"))
        assertEquals("Artist", LrcLib.cleanQuery("Artist  "))
    }

    @Test
    fun `selectBestTrack prefers synced lyrics within duration tolerance`() {
        val candidates = listOf(
            Track(id = 1, trackName = "Song", artistName = "Artist", duration = 200.0, plainLyrics = "plain"),
            Track(id = 2, trackName = "Song", artistName = "Artist", duration = 202.0, syncedLyrics = "[00:01.00] line"),
            Track(id = 3, trackName = "Song", artistName = "Artist", duration = 260.0, syncedLyrics = "[00:01.00] live"),
        )
        val selected = LrcLib.selectBestTrack(candidates, durationSeconds = 201L)
        assertEquals(2L, selected?.id)
    }

    @Test
    fun `lyrics falls back to search when exact returns null`() = runBlocking {
        var searchCalled = false
        val result = LrcLib.lyrics(
            artist = "Artist",
            title = "Track (Official Video)",
            durationSeconds = 180L,
            getExactFn = { _, _, _, _ -> null },
            searchFn = { artist, title ->
                searchCalled = true
                assertEquals("Artist", artist)
                assertEquals("Track", title)
                listOf(Track(duration = 181.0, syncedLyrics = "[00:00.00] hello"))
            }
        )
        assertTrue(searchCalled)
        assertEquals("[00:00.00] hello", result?.getOrNull()?.synced)
    }

    @Test
    fun `lyrics treats 404 from exact lookup as miss and falls back to search`() = runBlocking {
        val result = LrcLib.lyrics(
            artist = "Artist",
            title = "Song",
            durationSeconds = 200L,
            getExactFn = { _, _, _, _ -> throw LrcLib.HttpException(404, "Not Found") },
            searchFn = { _, _ ->
                listOf(Track(duration = 200.0, plainLyrics = "just plain"))
            }
        )
        assertNull(result?.getOrNull()?.synced)
        assertEquals("just plain", result?.getOrNull()?.plain)
    }

    @Test
    fun `isAllowedRedirectUrl permits only https lrclib hosts`() {
        assertTrue(LrcLib.isAllowedRedirectUrl("https://lrclib.net/api/get".toHttpUrl()))
        assertTrue(LrcLib.isAllowedRedirectUrl("https://api.lrclib.net/v1".toHttpUrl()))
        assertFalse(LrcLib.isAllowedRedirectUrl("http://lrclib.net/api/get".toHttpUrl()))
        assertFalse(LrcLib.isAllowedRedirectUrl("https://evil.example.com/api/get".toHttpUrl()))
    }

    @Test
    fun `computeRetryDelayMs honors Retry-After and clamps at max`() {
        assertEquals(300L, LrcLib.computeRetryDelayMs(attempt = 0, retryAfterMs = null, jitterProvider = { 0L }))
        assertEquals(650L, LrcLib.computeRetryDelayMs(attempt = 1, retryAfterMs = null, jitterProvider = { 50L }))
        assertEquals(2_000L, LrcLib.computeRetryDelayMs(attempt = 0, retryAfterMs = 2_000L, jitterProvider = { 0L }))
        assertEquals(10_000L, LrcLib.computeRetryDelayMs(attempt = 5, retryAfterMs = 20_000L, jitterProvider = { 100L }))
        assertNotNull(LrcLib.parseRetryAfterMs("5"))
        assertNull(LrcLib.parseRetryAfterMs("invalid"))
    }
}
