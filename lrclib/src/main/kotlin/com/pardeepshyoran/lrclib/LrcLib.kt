package com.pardeepshyoran.lrclib

import com.pardeepshyoran.lrclib.models.Track
import java.io.IOException
import java.net.ProtocolException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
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

data class LyricsResult(
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean = false,
)

object LrcLib {
    private const val BASE_URL = "https://lrclib.net/api"
    private const val USER_AGENT = "ViMusic-Android (https://github.com/Pardeep-Shyoran/ViMusic)"

    private const val MAX_RETRIES = 2
    private const val BASE_RETRY_DELAY_MS = 300L
    private const val MAX_RETRY_DELAY_MS = 10_000L
    private const val JITTER_MAX_MS = 250
    private val RETRYABLE_STATUS_CODES = setOf(429, 500, 502, 503, 504)
    private val REDIRECT_STATUS_CODES = setOf(300, 301, 302, 303, 307, 308)
    private const val MAX_REDIRECTS = 5
    private val ALLOWED_REDIRECT_HOST_SUFFIXES = setOf("lrclib.net")

    internal const val DURATION_TOLERANCE_SECONDS = 5.0
    private val FEAT_REGEX = Regex("""\s*[\[(](?:feat|ft)\.?\s+[^)\]]+[\])]""", RegexOption.IGNORE_CASE)
    private val VIDEO_NOISE_REGEX = Regex(
        """\s*[\[(](?:official\s*(?:music\s*)?(?:video|audio|lyric\s*video|lyrics|visualizer|mv|hd|4k)|lyrics?\s*video|audio|explicit|remastered(?:\s+\d{4})?|mv)[\])]""",
        RegexOption.IGNORE_CASE
    )
    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")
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

                val nextRequest = currentRequest.newBuilder().url(targetUrl).build()
                response.close()
                currentRequest = nextRequest
            }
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

    suspend fun lyrics(
        artist: String,
        title: String,
        durationSeconds: Long,
        album: String? = null,
    ): Result<LyricsResult?>? = lyrics(
        artist = artist,
        title = title,
        durationSeconds = durationSeconds,
        album = album,
        getExactFn = ::getExact,
        searchFn = ::search,
    )

    internal suspend fun lyrics(
        artist: String,
        title: String,
        durationSeconds: Long,
        album: String? = null,
        getExactFn: suspend (artist: String, title: String, durationSeconds: Long, album: String?) -> Track?,
        searchFn: suspend (artist: String, title: String) -> List<Track>,
    ): Result<LyricsResult?>? {
        val cleanedTitle = cleanQuery(title)
        val cleanedArtist = cleanQuery(artist)
        if (cleanedTitle.isEmpty()) return Result.success(null)

        return runCatching {
            if (cleanedArtist.isNotEmpty() && durationSeconds > 0L) {
                val exact = try {
                    getExactFn(cleanedArtist, cleanedTitle, durationSeconds, album?.trim()?.takeIf { it.isNotEmpty() })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    if (e.statusCode == 404) null else throw e
                }
                exact?.toLyricsResult()?.let { return@runCatching it }
            }

            val candidates = searchFn(cleanedArtist, cleanedTitle)
            selectBestTrack(candidates, durationSeconds)?.toLyricsResult()
        }.recoverIfCancelled()
    }

    internal fun cleanQuery(input: String): String {
        val withoutFeat = FEAT_REGEX.replace(input, "")
        val withoutNoise = VIDEO_NOISE_REGEX.replace(withoutFeat, "")
        return MULTI_SPACE_REGEX.replace(withoutNoise, " ").trim()
    }

    internal fun selectBestTrack(candidates: List<Track>, durationSeconds: Long): Track? {
        if (candidates.isEmpty()) return null
        val usable = candidates.filter {
            !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() || it.instrumental
        }
        if (usable.isEmpty()) return null

        val durationMatched = if (durationSeconds > 0L) {
            usable.filter { track ->
                val d = track.duration ?: return@filter false
                abs(d - durationSeconds.toDouble()) <= DURATION_TOLERANCE_SECONDS
            }
        } else {
            emptyList()
        }

        val pool = durationMatched.ifEmpty { usable }
        return pool.minWithOrNull(
            compareByDescending<Track> { !it.syncedLyrics.isNullOrBlank() }
                .thenByDescending { !it.plainLyrics.isNullOrBlank() }
                .thenBy { track ->
                    if (durationSeconds > 0L && track.duration != null) {
                        abs(track.duration - durationSeconds.toDouble())
                    } else {
                        Double.MAX_VALUE
                    }
                }
        )
    }

    private fun Track.toLyricsResult(): LyricsResult? {
        val synced = syncedLyrics?.trim()?.takeIf { it.isNotEmpty() }
        val plain = plainLyrics?.trim()?.takeIf { it.isNotEmpty() }
        if (synced == null && plain == null && !instrumental) return null
        return LyricsResult(synced = synced, plain = plain, instrumental = instrumental)
    }

    private suspend fun getExact(
        artist: String,
        title: String,
        durationSeconds: Long,
        album: String?,
    ): Track? {
        val url = "$BASE_URL/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("duration", durationSeconds.toString())
            .apply {
                if (!album.isNullOrBlank()) {
                    addQueryParameter("album_name", album)
                }
            }
            .build()

        val bodyText = executeTextWithRetries(url, allowNotFound = true) ?: return null
        return json.decodeFromString<Track>(bodyText)
    }

    private suspend fun search(artist: String, title: String): List<Track> {
        val url = "$BASE_URL/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .apply {
                if (artist.isNotBlank()) {
                    addQueryParameter("artist_name", artist)
                }
            }
            .build()

        val bodyText = executeTextWithRetries(url, allowNotFound = true) ?: return emptyList()
        return json.decodeFromString<List<Track>>(bodyText)
    }

    private suspend fun executeTextWithRetries(
        url: HttpUrl,
        allowNotFound: Boolean,
        maxRetries: Int = MAX_RETRIES,
    ): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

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
            if (allowNotFound && result.code == 404) {
                return null
            }

            val error = HttpException(result.code, result.message)
            lastError = error
            if (result.code !in RETRYABLE_STATUS_CODES || attempt == maxRetries) {
                throw error
            }
            delay(computeRetryDelayMs(attempt, result.retryAfterMs))
        }
        throw (lastError ?: IOException("LRCLIB request failed for $url"))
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

    private fun <T> Result<T>.recoverIfCancelled(): Result<T>? {
        val error = exceptionOrNull()
        return if (error is CancellationException) {
            throw error
        } else {
            this
        }
    }
}
