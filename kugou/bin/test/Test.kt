import it.vfsfitvnm.kugou.KuGou
import it.vfsfitvnm.kugou.models.DownloadLyricsResponse
import it.vfsfitvnm.kugou.models.SearchLyricsResponse
import it.vfsfitvnm.kugou.models.SearchSongResponse
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Test {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Test
    fun `LRC sentences regex supports 1-digit minutes, 2-digit and 3-digit millis, and multi-tag lines`() {
        val lrc = """
            [0:05.12]Short minute
            [01:10.45]Standard two-digit
            [02:03.456]Three-digit millis
            [00:30.5]Single-digit tenths
            [00:40]Whole seconds
            [00:15.00][03:00.250]Chorus line
            Invalid line without timestamp
        """.trimIndent()

        val sentences = KuGou.Lyrics(lrc).sentences
        assertEquals(
            listOf(
                0L to "",
                5_120L to "Short minute",
                15_000L to "Chorus line",
                30_500L to "Single-digit tenths",
                40_000L to "Whole seconds",
                70_450L to "Standard two-digit",
                123_456L to "Three-digit millis",
                180_250L to "Chorus line",
            ),
            sentences,
        )
    }

    @Test
    fun `normalize strips metadata and credits without dropping first real lyric line and decodes HTML entities`() {
        val raw = """
            [ti:Sample Song]
            [ar:Sample Artist]
            [offset:0]
            Sample Song - Sample Artist
            [0:00.50]Written by：Composer Name
            [00:01.234]作曲 : 创作者
            [00:12.34]I&apos;m singing &quot;loud&quot; &amp; clear &lt;3&#39;s &#x21;
            [00:15.00]Line&nbsp;two &amp;apos;
        """.trimIndent()

        val normalized = KuGou.Lyrics(raw).normalize()
        assertEquals(
            """
            [00:12.34]I'm singing "loud" & clear <3's !
            [00:15.00]Line two &apos;
            """.trimIndent(),
            normalized.value,
        )

        // When no credit line follows, a single leading lyric line must NOT be dropped
        val singleLyricAfterTags = """
            [ti:Short]
            [00:05.00]Only line
        """.trimIndent()
        assertEquals("[00:05.00]Only line", KuGou.Lyrics(singleLyricAfterTags).normalize().value)
    }

    @Test
    fun `KuGou DTOs safely deserialize null or error JSON payloads without throwing`() {
        val songEmpty = json.decodeFromString<SearchSongResponse>("{}")
        assertNull(songEmpty.data)

        val songNullData = json.decodeFromString<SearchSongResponse>("""{"status":0,"errcode":20010,"data":null}""")
        assertNull(songNullData.data)

        val songNullInfo = json.decodeFromString<SearchSongResponse>("""{"data":{"info":null}}""")
        assertNull(songNullInfo.data?.info)

        val lyricsEmpty = json.decodeFromString<SearchLyricsResponse>("""{"status":404,"candidates":null}""")
        assertNull(lyricsEmpty.candidates)

        val lyricsPartial = json.decodeFromString<SearchLyricsResponse>("""{"candidates":[{"id":123}]}""")
        assertEquals(123L, lyricsPartial.candidates?.firstOrNull()?.id)
        assertNull(lyricsPartial.candidates?.firstOrNull()?.accessKey)

        val downloadNull = json.decodeFromString<DownloadLyricsResponse>("""{"status":500,"content":null}""")
        assertNull(downloadNull.content)
        val downloadEmpty = json.decodeFromString<DownloadLyricsResponse>("{}")
        assertNull(downloadEmpty.content)
    }

    @Test
    fun `Retry-After parsing and jittered backoff are bounded`() {
        assertEquals(2000L, KuGou.parseRetryAfterMs("2"))
        assertEquals(10_000L, KuGou.parseRetryAfterMs("3600"))
        assertEquals(0L, KuGou.parseRetryAfterMs("-5"))
        assertNull(KuGou.parseRetryAfterMs("invalid"))

        val delayWithHeader = KuGou.computeRetryDelayMs(attempt = 0, retryAfterMs = 1500L) { 125L }
        assertEquals(1625L, delayWithHeader)

        val delayWithExponentialBackoff = KuGou.computeRetryDelayMs(attempt = 2, retryAfterMs = null) { 50L }
        assertEquals(1250L, delayWithExponentialBackoff)
        assertTrue(KuGou.computeRetryDelayMs(attempt = 1, retryAfterMs = 10_000L) { 250L } <= 10_000L)
        assertNotNull(KuGou.keyword("Artist & Guest", "Track (feat. Someone)"))
    }
}
