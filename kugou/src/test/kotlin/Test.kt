import com.sun.net.httpserver.HttpServer
import com.pardeepshyoran.kugou.KuGou
import com.pardeepshyoran.kugou.models.DownloadLyricsResponse
import com.pardeepshyoran.kugou.models.SearchLyricsResponse
import com.pardeepshyoran.kugou.models.SearchSongResponse
import java.io.IOException
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `KuGou redirect allowlist accepts kugou HTTPS hosts and rejects untrusted targets`() {
        assertTrue(KuGou.isAllowedRedirectUrl("https://krcs.kugou.com/search".toHttpUrl()))
        assertTrue(KuGou.isAllowedRedirectUrl("https://mobileservice.kugou.com/api/v3/search/song".toHttpUrl()))
        assertTrue(KuGou.isAllowedRedirectUrl("https://kugou.com/".toHttpUrl()))

        assertFalse(KuGou.isAllowedRedirectUrl("http://krcs.kugou.com/search".toHttpUrl()))
        assertFalse(KuGou.isAllowedRedirectUrl("https://notkugou.com/search".toHttpUrl()))
        assertFalse(KuGou.isAllowedRedirectUrl("https://kugou.com.evil.com/search".toHttpUrl()))
        assertFalse(KuGou.isAllowedRedirectUrl("https://evil.example/leak".toHttpUrl()))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/evil") { exchange ->
            exchange.responseHeaders.add("Location", "https://evil.example/leak")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/downgrade") { exchange ->
            exchange.responseHeaders.add("Location", "http://krcs.kugou.com/search")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        try {
            val port = server.address.port
            for (path in listOf("/evil", "/downgrade")) {
                val request = Request.Builder().url("http://127.0.0.1:$port$path").get().build()
                val thrown = runCatching { KuGou.okHttpClient.newCall(request).execute().close() }.exceptionOrNull()
                assertTrue("Expected IOException for $path, got $thrown", thrown is IOException)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `KuGou lyrics deduplicates hash lookups across tolerances and falls back to keyword on blank normalized lyrics`() = runBlocking {
        val hashLookupCounts = mutableMapOf<String, Int>()
        var keywordCalls = 0

        val result = KuGou.lyrics(
            artist = "Artist",
            title = "Song",
            duration = 200L,
            searchSongFn = {
                listOf(
                    SearchSongResponse.Data.Info(duration = 200L, hash = "HASH_A"),
                    SearchSongResponse.Data.Info(duration = 202L, hash = "HASH_B"),
                    SearchSongResponse.Data.Info(duration = 203L, hash = "HASH_A"),
                )
            },
            searchLyricsByHashFn = { hash ->
                hashLookupCounts[hash] = (hashLookupCounts[hash] ?: 0) + 1
                when (hash) {
                    "HASH_A" -> listOf(SearchLyricsResponse.Candidate(id = 1L, accessKey = "keyA"))
                    else -> emptyList()
                }
            },
            searchLyricsByKeywordFn = {
                keywordCalls++
                listOf(SearchLyricsResponse.Candidate(id = 2L, accessKey = "keyKeyword"))
            },
            downloadLyricsFn = { id, _ ->
                when (id) {
                    1L -> KuGou.Lyrics("[ti:Song]\n[ar:Artist]\n[00:01.00]Written by: Author")
                    2L -> KuGou.Lyrics("[ti:Song]\n[00:10.00]Actual lyric line")
                    else -> null
                }
            },
        )

        assertEquals(1, hashLookupCounts["HASH_A"])
        assertEquals(1, hashLookupCounts["HASH_B"])
        assertEquals(1, keywordCalls)
        assertEquals("[00:10.00]Actual lyric line", result?.getOrNull()?.value)
    }

    @Test
    fun `KuGou lyrics checks up to 3 candidates per hash and keyword when earlier candidates fail or are blank`() = runBlocking {
        val attemptedIds = mutableListOf<Long>()

        val resultFromHash = KuGou.lyrics(
            artist = "Artist",
            title = "Song",
            duration = 200L,
            searchSongFn = { listOf(SearchSongResponse.Data.Info(duration = 200L, hash = "HASH_1")) },
            searchLyricsByHashFn = {
                listOf(
                    SearchLyricsResponse.Candidate(id = 10L, accessKey = "k10"),
                    SearchLyricsResponse.Candidate(id = 11L, accessKey = "k11"),
                    SearchLyricsResponse.Candidate(id = 12L, accessKey = "k12"),
                    SearchLyricsResponse.Candidate(id = 13L, accessKey = "k13"),
                )
            },
            searchLyricsByKeywordFn = { emptyList() },
            downloadLyricsFn = { id, _ ->
                attemptedIds.add(id)
                when (id) {
                    10L -> throw IOException("transient candidate 0 error")
                    11L -> KuGou.Lyrics("[ti:Song]\n[00:01.00]Written by: Credit Only")
                    12L -> KuGou.Lyrics("[00:12.00]Third candidate wins")
                    else -> KuGou.Lyrics("[00:15.00]Fourth should not be tried")
                }
            },
        )
        assertEquals(listOf(10L, 11L, 12L), attemptedIds)
        assertEquals("[00:12.00]Third candidate wins", resultFromHash?.getOrNull()?.value)

        // When hash has 4 bad candidates, only 3 are tried before falling back to keyword (up to 3 there too)
        val fallbackAttemptedIds = mutableListOf<Long>()
        val resultFromKeyword = KuGou.lyrics(
            artist = "Artist",
            title = "Song",
            duration = 200L,
            searchSongFn = { listOf(SearchSongResponse.Data.Info(duration = 200L, hash = "HASH_2")) },
            searchLyricsByHashFn = {
                listOf(
                    SearchLyricsResponse.Candidate(id = 1L, accessKey = "k1"),
                    SearchLyricsResponse.Candidate(id = 2L, accessKey = "k2"),
                    SearchLyricsResponse.Candidate(id = 3L, accessKey = "k3"),
                    SearchLyricsResponse.Candidate(id = 4L, accessKey = "k4"),
                )
            },
            searchLyricsByKeywordFn = {
                listOf(
                    SearchLyricsResponse.Candidate(id = 20L, accessKey = "k20"),
                    SearchLyricsResponse.Candidate(id = 21L, accessKey = "k21"),
                )
            },
            downloadLyricsFn = { id, _ ->
                fallbackAttemptedIds.add(id)
                when (id) {
                    21L -> KuGou.Lyrics("[00:20.00]Keyword second candidate")
                    else -> null
                }
            },
        )
        assertEquals(listOf(1L, 2L, 3L, 20L, 21L), fallbackAttemptedIds)
        assertEquals("[00:20.00]Keyword second candidate", resultFromKeyword?.getOrNull()?.value)
    }

    @Test
    fun `KuGou keyword strips feat and ft case-insensitively`() {
        assertEquals("Artist、Guest - Track", KuGou.keyword("Artist", "Track (feat. Guest)"))
        assertEquals("Artist、Guest - Track", KuGou.keyword("Artist", "Track (Feat. Guest)"))
        assertEquals("Artist、Guest - Track", KuGou.keyword("Artist", "Track (FEAT. Guest)"))
        assertEquals("Artist、Guest - Track", KuGou.keyword("Artist", "Track (ft. Guest)"))
        assertEquals("Artist、Guest - Track", KuGou.keyword("Artist", "Track (FT. Guest)"))
        assertEquals("Artist、Guest - Track", KuGou.keyword("Artist", "Track (Ft Guest)"))
        assertEquals("Artist、A、B - Track (Live)", KuGou.keyword("Artist", "Track (Feat. A & B) (Live)"))
    }
}
