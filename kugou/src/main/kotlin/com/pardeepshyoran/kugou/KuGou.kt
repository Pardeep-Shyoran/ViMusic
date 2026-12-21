package com.pardeepshyoran.kugou

import com.pardeepshyoran.kugou.models.DownloadLyricsResponse
import com.pardeepshyoran.kugou.models.SearchLyricsResponse
import com.pardeepshyoran.kugou.models.SearchSongResponse
import java.io.IOException
import java.net.ProtocolException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.brotli.BrotliInterceptor

object KuGou {
    private const val KRCS_BASE_URL = "https://krcs.kugou.com"
    private const val SEARCH_SONG_URL = "https://mobileservice.kugou.com/api/v3/search/song"
    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val MAX_RETRIES = 3
    private const val BASE_RETRY_DELAY_MS = 300L
    private const val MAX_RETRY_DELAY_MS = 10_000L
    private const val JITTER_MAX_MS = 250
    private val RETRYABLE_STATUS_CODES = setOf(429, 500, 502, 503, 504)
    private val REDIRECT_STATUS_CODES = setOf(300, 301, 302, 303, 307, 308)
    private const val MAX_REDIRECTS = 10
    private val ALLOWED_REDIRECT_HOST_SUFFIXES = setOf("kugou.com")

    private const val MAX_CANDIDATE_ATTEMPTS = 3
    private val FEAT_REGEX = Regex("""\s*\((?:feat|ft)\.?\s+([^)]+)\)""", RegexOption.IGNORE_CASE)
    private val random = SecureRandom()

    @OptIn(ExperimentalSerializationApi::class)
    internal val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    internal val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(BrotliInterceptor)
            .addInterceptor(RedirectAllowlistInterceptor)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    internal fun isAllowedRedirectUrl(url: HttpUrl): Boolean {
        if (!url.isHttps) return false
        val normalizedHost = url.host.lowercase(Locale.ROOT).trimEnd('.')
        return ALLOWED_REDIRECT_HOST_SUFFIXES.any { suffix ->
            normalizedHost == suffix || normalizedHost.endsWith(".$suffix")
        }
    }

    private object RedirectAllowlistInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var currentRequest = chain.request()
            var redirectCount = 0

            while (true) {
                val response = chain.proceed(currentRequest)
                if (response.code !in REDIRECT_STATUS_CODES) {
                    return response
                }

                val location = response.header("Location")?.takeIf { it.isNotBlank() }
                    ?: return response

                val targetUrl = currentRequest.url.resolve(location)
                if (targetUrl == null || !isAllowedRedirectUrl(targetUrl)) {
                    response.close()
                    throw IOException(
                        "Blocked redirect to untrusted URL: ${targetUrl?.let { "${it.scheme}://${it.host}" } ?: location}"
                    )
                }

                redirectCount++
                if (redirectCount > MAX_REDIRECTS) {
                    response.close()
                    throw ProtocolException("Too many follow-up requests: $redirectCount")
                }

                val nextRequest = buildRedirectRequest(currentRequest, response.code, targetUrl)
                response.close()
                currentRequest = nextRequest
            }
        }

        private fun buildRedirectRequest(
            currentRequest: Request,
            statusCode: Int,
            targetUrl: HttpUrl,
        ): Request {
            val builder = currentRequest.newBuilder().url(targetUrl)

            if (statusCode != 307 && statusCode != 308) {
                val method = currentRequest.method
                if (method != "GET" && method != "HEAD") {
                    builder.method("GET", null)
                    builder.removeHeader("Transfer-Encoding")
                    builder.removeHeader("Content-Length")
                    builder.removeHeader("Content-Type")
                }
            }

            if (targetUrl.host != currentRequest.url.host ||
                targetUrl.port != currentRequest.url.port ||
                targetUrl.scheme != currentRequest.url.scheme
            ) {
                builder.removeHeader("Authorization")
                builder.removeHeader("Cookie")
                builder.removeHeader("Proxy-Authorization")
            }

            return builder.build()
        }
    }

    internal class HttpException(
        val statusCode: Int,
        val statusMessage: String,
    ) : IOException("HTTP $statusCode $statusMessage".trim())

    private data class CallResult(
        val code: Int,
        val message: String,
        val retryAfterMs: Long?,
        val bodyText: String,
    )

    suspend fun lyrics(artist: String, title: String, duration: Long): Result<Lyrics?>? =
        lyrics(
            artist = artist,
            title = title,
            duration = duration,
            searchSongFn = ::searchSong,
            searchLyricsByHashFn = ::searchLyricsByHash,
            searchLyricsByKeywordFn = ::searchLyricsByKeyword,
            downloadLyricsFn = ::downloadLyrics,
        )

    internal suspend fun lyrics(
        artist: String,
        title: String,
        duration: Long,
        searchSongFn: suspend (String) -> List<SearchSongResponse.Data.Info>,
        searchLyricsByHashFn: suspend (String) -> List<SearchLyricsResponse.Candidate>,
        searchLyricsByKeywordFn: suspend (String) -> List<SearchLyricsResponse.Candidate>,
        downloadLyricsFn: suspend (Long, String) -> Lyrics?,
    ): Result<Lyrics?>? {
        return runCatching {
            val keyword = keyword(artist, title)
            val infoByKeyword = searchSongFn(keyword)

            if (infoByKeyword.isNotEmpty()) {
                val attemptedHashes = HashSet<String>()
                var tolerance = 0

                while (tolerance <= 5) {
                    for (info in infoByKeyword) {
                        val songDuration = info.duration ?: continue
                        val hash = info.hash?.takeIf { it.isNotBlank() } ?: continue
                        if (songDuration in (duration - tolerance)..(duration + tolerance) &&
                            attemptedHashes.add(hash)
                        ) {
                            tryCandidateLyrics(
                                candidates = searchLyricsByHashFn(hash),
                                downloadLyricsFn = downloadLyricsFn,
                            )?.let { return@runCatching it }
                        }
                    }

                    tolerance++
                }
            }

            tryCandidateLyrics(
                candidates = searchLyricsByKeywordFn(keyword),
                downloadLyricsFn = downloadLyricsFn,
            )?.let { return@runCatching it }

            null
        }.recoverIfCancelled()
    }

    private suspend fun tryCandidateLyrics(
        candidates: List<SearchLyricsResponse.Candidate>,
        downloadLyricsFn: suspend (Long, String) -> Lyrics?,
    ): Lyrics? {
        val validCandidates = candidates
            .asSequence()
            .filter { it.id != null && !it.accessKey.isNullOrBlank() }
            .take(MAX_CANDIDATE_ATTEMPTS)

        for (candidate in validCandidates) {
            val id = candidate.id ?: continue
            val accessKey = candidate.accessKey?.takeIf { it.isNotBlank() } ?: continue
            val normalized = try {
                downloadLyricsFn(id, accessKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
                ?.normalize()
                ?.takeIf { it.value.isNotBlank() }

            if (normalized != null) {
                return normalized
            }
        }
        return null
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun downloadLyrics(id: Long, accessKey: String): Lyrics? {
        val url = "$KRCS_BASE_URL/download".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "pc")
            .addQueryParameter("fmt", "lrc")
            .addQueryParameter("id", id.toString())
            .addQueryParameter("accesskey", accessKey)
            .build()

        val encoded = getJson<DownloadLyricsResponse>(url).content?.takeIf { it.isNotBlank() } ?: return null
        val decoded = runCatching {
            Base64.Mime.decode(encoded).decodeToString()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return Lyrics(decoded)
    }

    private suspend fun searchLyricsByHash(hash: String): List<SearchLyricsResponse.Candidate> {
        val url = "$KRCS_BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "mobi")
            .addQueryParameter("hash", hash)
            .build()

        return getJson<SearchLyricsResponse>(url).candidates.orEmpty()
    }

    private suspend fun searchLyricsByKeyword(keyword: String): List<SearchLyricsResponse.Candidate> {
        val url = "$KRCS_BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "mobi")
            .addQueryParameter("keyword", keyword)
            .build()

        return getJson<SearchLyricsResponse>(url).candidates.orEmpty()
    }

    private suspend fun searchSong(keyword: String): List<SearchSongResponse.Data.Info> {
        val url = SEARCH_SONG_URL.toHttpUrl().newBuilder()
            .addQueryParameter("version", "9108")
            .addQueryParameter("plat", "0")
            .addQueryParameter("pagesize", "8")
            .addQueryParameter("showtype", "0")
            .addQueryParameter("keyword", keyword)
            .build()

        return getJson<SearchSongResponse>(url).data?.info.orEmpty()
    }

    private suspend inline fun <reified T> getJson(url: okhttp3.HttpUrl): T {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()

        val bodyText = executeTextWithRetries(request)
        return json.decodeFromString(bodyText)
    }

    private suspend fun executeTextWithRetries(
        request: Request,
        maxRetries: Int = MAX_RETRIES,
    ): String {
        var lastError: Throwable? = null
        for (attempt in 0..maxRetries) {
            val result = try {
                awaitCall(request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt == maxRetries) throw e
                delay(computeRetryDelayMs(attempt, retryAfterMs = null))
                continue
            }

            if (result.code in 200..299) {
                return result.bodyText
            }

            val error = HttpException(result.code, result.message)
            lastError = error
            if (result.code !in RETRYABLE_STATUS_CODES || attempt == maxRetries) {
                throw error
            }
            delay(computeRetryDelayMs(attempt, result.retryAfterMs))
        }
        throw (lastError ?: IOException("KuGou request failed for ${request.url}"))
    }

    private suspend fun awaitCall(request: Request): CallResult =
        suspendCancellableCoroutine { continuation ->
            val call = okHttpClient.newCall(request)
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        try {
                            val bodyText = res.body.string()
                            val retryAfterMs = parseRetryAfterMs(res.header("Retry-After"))
                            if (!continuation.isCancelled) {
                                continuation.resume(
                                    CallResult(
                                        code = res.code,
                                        message = res.message,
                                        retryAfterMs = retryAfterMs,
                                        bodyText = bodyText,
                                    )
                                )
                            }
                        } catch (e: IOException) {
                            if (!continuation.isCancelled) {
                                continuation.resumeWithException(e)
                            }
                        }
                    }
                }
            })
        }

    internal fun parseRetryAfterMs(header: String?): Long? {
        val seconds = header?.trim()?.toLongOrNull() ?: return null
        return (seconds.coerceAtLeast(0L) * 1000L).coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    internal fun computeRetryDelayMs(
        attempt: Int,
        retryAfterMs: Long?,
        jitterProvider: () -> Long = { random.nextInt(JITTER_MAX_MS + 1).toLong() },
    ): Long {
        val baseMs = retryAfterMs ?: (BASE_RETRY_DELAY_MS * (1L shl attempt))
        val jitterMs = jitterProvider().coerceIn(0L, JITTER_MAX_MS.toLong())
        return (baseMs + jitterMs).coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    internal fun keyword(artist: String, title: String): String {
        val featuring = FEAT_REGEX.findAll(title)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val newTitle = FEAT_REGEX.replace(title, "").trim()

        val newArtist = (if (featuring.isEmpty()) artist else "$artist, ${featuring.joinToString(", ")}")
            .replace(", ", "、")
            .replace(" & ", "、")
            .replace(".", "")

        return "$newArtist - $newTitle"
    }

    @JvmInline
    value class Lyrics(val value: String) : CharSequence by value {
        val sentences: List<Pair<Long, String>>
            get() {
                val parsed = mutableListOf<Pair<Long, String>>()
                val normalizedText = value.replace("\r\n", "\n").replace('\r', '\n').trim()
                for (rawLine in normalizedText.lineSequence()) {
                    val line = rawLine.trimStart()
                    if (line.isEmpty()) continue

                    val timestamps = mutableListOf<Long>()
                    var pos = 0
                    while (pos < line.length) {
                        val match = LRC_TIMESTAMP_REGEX.matchAt(line, pos) ?: break
                        val minutes = match.groupValues[1].toLongOrNull() ?: break
                        val seconds = match.groupValues[2].toLongOrNull() ?: break
                        val fraction = match.groupValues[3]
                        val millis = when (fraction.length) {
                            0 -> 0L
                            1 -> (fraction.toLongOrNull() ?: 0L) * 100L
                            2 -> (fraction.toLongOrNull() ?: 0L) * 10L
                            else -> fraction.take(3).toLongOrNull() ?: 0L
                        }
                        timestamps.add(minutes * 60_000L + seconds * 1_000L + millis)
                        pos = match.range.last + 1
                        while (pos < line.length && line[pos] == ' ' && line.getOrNull(pos + 1) == '[') {
                            pos++
                        }
                    }

                    if (timestamps.isNotEmpty()) {
                        val text = line.substring(pos).trimStart().decodeHtmlEntities()
                        for (timestamp in timestamps) {
                            parsed.add(timestamp to text)
                        }
                    }
                }

                parsed.sortBy { it.first }
                return mutableListOf(0L to "").apply { addAll(parsed) }
            }

        fun normalize(): Lyrics {
            val normalizedText = value.replace("\r\n", "\n").replace('\r', '\n').trim()
            if (normalizedText.isEmpty()) return Lyrics("")

            val lines = normalizedText.lines()
            var index = 0

            while (index < lines.size) {
                val trimmed = lines[index].trim()
                if (trimmed.isEmpty() || isMetadataTagLine(trimmed) || isCreditLine(trimmed)) {
                    index++
                    continue
                }

                // A single leading title/artist line before credit lines can be skipped only if a credit line follows.
                if (index + 1 < lines.size && isCreditLine(lines[index + 1].trim())) {
                    index++
                    continue
                }

                break
            }

            val remaining = lines
                .drop(index)
                .joinToString("\n")
                .trim()
                .decodeHtmlEntities()

            return Lyrics(remaining)
        }

        internal companion object {
            private val LRC_TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
            private val LEADING_TIMESTAMPS_REGEX = Regex("""^(?:\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?]\s*)+""")
            private val METADATA_TAG_PREFIXES = listOf(
                "[ti:", "[ar:", "[al:", "[by:", "[hash:", "[sign:", "[qq:", "[total:",
                "[offset:", "[id:", "[kana:", "[language:", "[length:", "[re:", "[ve:",
            )
            private val CREDIT_PREFIX_REGEX = Regex(
                """^(?:Written by|Lyrics by|Composed by|Producer|Arranger|Mixing|Mastering|作曲|作词|编曲|制作人|混音|母带|演唱)\s*[:：]""",
                RegexOption.IGNORE_CASE,
            )
            private val HTML_ENTITY_REGEX = Regex("""&(#x[0-9a-fA-F]+|#\d+|apos|quot|amp|lt|gt|nbsp);""")

            private fun isMetadataTagLine(line: String): Boolean =
                METADATA_TAG_PREFIXES.any { prefix -> line.startsWith(prefix, ignoreCase = true) }

            private fun isCreditLine(line: String): Boolean {
                val stripped = LEADING_TIMESTAMPS_REGEX.replaceFirst(line, "").trimStart()
                if (stripped.length == line.length) return false
                return CREDIT_PREFIX_REGEX.containsMatchIn(stripped)
            }

            internal fun String.decodeHtmlEntities(): String =
                HTML_ENTITY_REGEX.replace(this) { match ->
                    when (val token = match.groupValues[1]) {
                        "apos" -> "'"
                        "quot" -> "\""
                        "amp" -> "&"
                        "lt" -> "<"
                        "gt" -> ">"
                        "nbsp" -> " "
                        else -> {
                            val codePoint = if (token.startsWith("#x", ignoreCase = true)) {
                                token.substring(2).toIntOrNull(16)
                            } else {
                                token.substring(1).toIntOrNull(10)
                            }
                            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                                String(Character.toChars(codePoint))
                            } else {
                                match.value
                            }
                        }
                    }
                }
        }
    }
}
