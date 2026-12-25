package com.pardeepshyoran.innertube

import com.pardeepshyoran.innertube.models.Context
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.innertube.models.Runs
import com.pardeepshyoran.innertube.models.Thumbnail
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable
import java.io.IOException
import java.net.ProtocolException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.brotli.BrotliInterceptor

object Innertube {
    private const val MUSIC_BASE_URL = "https://music.youtube.com"
    private const val YOUTUBE_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val MAX_RETRIES = 2
    private const val BASE_RETRY_DELAY_MS = 250L
    private const val RETRY_JITTER_MS = 150
    private const val MAX_RETRY_DELAY_MS = 5_000L
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val RETRYABLE_STATUS_CODES = setOf(429, 500, 502, 503, 504)
    private val REDIRECT_STATUS_CODES = setOf(300, 301, 302, 303, 307, 308)
    private const val MAX_REDIRECTS = 10
    private val ALLOWED_REDIRECT_HOST_SUFFIXES = setOf(
        "youtube.com",
        "youtube-nocookie.com",
        "googlevideo.com",
        "gstatic.com",
        "googleapis.com",
        "googleusercontent.com",
        "ggpht.com",
        "ytimg.com",
    )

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
            .connectTimeout(16, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .writeTimeout(16, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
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

    internal const val browse = "/youtubei/v1/browse"
    internal const val next = "/youtubei/v1/next"
    internal const val player = "/youtubei/v1/player"
    internal const val youtubePlayer = "https://www.youtube.com/youtubei/v1/player"
    internal const val queue = "/youtubei/v1/music/get_queue"
    internal const val search = "/youtubei/v1/search"
    internal const val searchSuggestions = "/youtubei/v1/music/get_search_suggestions"
    private const val visitorIdEndpoint = "/youtubei/v1/visitor_id"
    private const val youtubeVisitorIdEndpoint = "https://www.youtube.com/youtubei/v1/visitor_id"
    private const val musicSwJsDataEndpoint = "https://music.youtube.com/sw.js_data"
    private const val youtubeSwJsDataEndpoint = "https://www.youtube.com/sw.js_data"

    private const val CPN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val VISITOR_DATA_TTL_MS = 6 * 60 * 60 * 1000L
    private val VISITOR_DATA_REGEX = Regex("\"VISITOR_DATA\":\"([^\"]+)\"")
    private val secureRandom = SecureRandom()

    private val defaultYoutubeWebContext = Context(
        client = Context.Client(
            clientName = "WEB",
            clientVersion = "2.20250101.00.00",
            platform = "DESKTOP",
            userAgent = Context.DefaultWeb.client.userAgent,
            clientId = 1,
        )
    )

    @Serializable
    private data class VisitorIdRequest(val context: Context = Context.DefaultWeb)

    @Serializable
    private data class VisitorIdResponse(val responseContext: ResponseContext? = null) {
        @Serializable
        data class ResponseContext(val visitorData: String? = null)
    }

    private class VisitorDataCache(
        private val context: Context,
        private val visitorIdUrl: String,
        private val swJsDataUrl: String,
        private val omitMusicOrigin: Boolean,
    ) {
        private val mutex = Mutex()

        @Volatile
        private var cachedVisitorData: String? = null

        @Volatile
        private var fetchedAtMs: Long = 0L

        fun invalidate() {
            cachedVisitorData = null
            fetchedAtMs = 0L
        }

        suspend fun get(forceRefresh: Boolean): String? {
            val now = System.currentTimeMillis()
            val current = cachedVisitorData
            if (!forceRefresh && !current.isNullOrBlank() && now - fetchedAtMs < VISITOR_DATA_TTL_MS) {
                return current
            }

            return mutex.withLock {
                val rechecked = cachedVisitorData
                val lockedNow = System.currentTimeMillis()
                if (!forceRefresh && !rechecked.isNullOrBlank() && lockedNow - fetchedAtMs < VISITOR_DATA_TTL_MS) {
                    return@withLock rechecked
                }

                val fetched = runCatchingNonCancellable {
                    post<VisitorIdRequest, VisitorIdResponse>(
                        pathOrUrl = visitorIdUrl,
                        body = VisitorIdRequest(context),
                        context = context,
                        omitMusicOrigin = omitMusicOrigin,
                    ).responseContext?.visitorData
                }?.getOrNull()?.takeIf { it.isNotBlank() } ?: runCatchingNonCancellable {
                    val html = getText(
                        url = swJsDataUrl,
                        userAgent = context.client.userAgent,
                        omitMusicOrigin = omitMusicOrigin,
                    )
                    VISITOR_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)
                }?.getOrNull()?.takeIf { it.isNotBlank() }

                if (fetched != null) {
                    cachedVisitorData = fetched
                    fetchedAtMs = System.currentTimeMillis()
                }
                fetched ?: cachedVisitorData
            }
        }
    }

    private val musicVisitorDataCache = VisitorDataCache(
        context = Context.DefaultWeb,
        visitorIdUrl = visitorIdEndpoint,
        swJsDataUrl = musicSwJsDataEndpoint,
        omitMusicOrigin = false,
    )

    private val youtubeVisitorDataCache = VisitorDataCache(
        context = defaultYoutubeWebContext,
        visitorIdUrl = youtubeVisitorIdEndpoint,
        swJsDataUrl = youtubeSwJsDataEndpoint,
        omitMusicOrigin = true,
    )

    internal suspend inline fun <reified Req, reified Res> post(
        pathOrUrl: String,
        body: Req,
        context: Context? = null,
        mask: String? = null,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        omitMusicOrigin: Boolean? = null,
    ): Res {
        val payload = json.encodeToString(body)
        val request = buildPostRequest(
            pathOrUrl = pathOrUrl,
            jsonBody = payload,
            context = context,
            mask = mask,
            queryParams = queryParams,
            extraHeaders = extraHeaders,
            omitMusicOrigin = omitMusicOrigin,
        )
        val responseText = executeText(request)
        return json.decodeFromString(responseText)
    }

    internal suspend fun getText(
        url: String,
        userAgent: String? = Context.DefaultWeb.client.userAgent,
        omitMusicOrigin: Boolean = false,
    ): String {
        val request = Request.Builder()
            .url(resolveHttpUrl(url, addPrettyPrint = false))
            .apply {
                userAgent?.let { header("User-Agent", it) }
                if (!omitMusicOrigin) {
                    header("Origin", MUSIC_BASE_URL)
                    header("Referer", "$MUSIC_BASE_URL/")
                }
            }
            .get()
            .build()
        return executeText(request)
    }

    internal fun buildPostRequest(
        pathOrUrl: String,
        jsonBody: String,
        context: Context? = null,
        mask: String? = null,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        omitMusicOrigin: Boolean? = null,
    ): Request {
        val url = resolveHttpUrl(pathOrUrl, addPrettyPrint = true, queryParams = queryParams)
        val shouldOmitOrigin = omitMusicOrigin
            ?: (context != null && context.client.clientName != Context.DefaultWeb.client.clientName)

        return Request.Builder()
            .url(url)
            .apply {
                header("X-Goog-Api-Key", YOUTUBE_API_KEY)
                val userAgent = context?.client?.userAgent ?: Context.DefaultWeb.client.userAgent
                userAgent?.let { header("User-Agent", it) }

                if (!shouldOmitOrigin) {
                    header("Origin", MUSIC_BASE_URL)
                    header("Referer", "$MUSIC_BASE_URL/")
                }

                if (context != null) {
                    context.client.clientId?.let { header("X-YouTube-Client-Name", it.toString()) }
                    header("X-YouTube-Client-Version", context.client.clientVersion)
                    context.client.visitorData?.let { header("X-Goog-Visitor-Id", it) }
                    context.client.apiFormatVersion?.let {
                        header("X-Goog-Api-Format-Version", it.toString())
                    }
                }

                mask?.let { header("X-Goog-FieldMask", it) }
                for ((name, value) in extraHeaders) {
                    header(name, value)
                }
            }
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun resolveHttpUrl(
        pathOrUrl: String,
        addPrettyPrint: Boolean,
        queryParams: Map<String, String> = emptyMap(),
    ): HttpUrl {
        val baseUrl = when {
            pathOrUrl.startsWith("https://", ignoreCase = true) -> pathOrUrl.toHttpUrl()
            pathOrUrl.startsWith("http://", ignoreCase = true) -> "https://${pathOrUrl.substring(7)}".toHttpUrl()
            else -> {
                val normalizedPath = if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl"
                "$MUSIC_BASE_URL$normalizedPath".toHttpUrl()
            }
        }

        return baseUrl.newBuilder().apply {
            if (addPrettyPrint && baseUrl.queryParameter("prettyPrint") == null) {
                addQueryParameter("prettyPrint", "false")
            }
            for ((name, value) in queryParams) {
                setQueryParameter(name, value)
            }
        }.build()
    }

    private suspend fun executeText(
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
                delay(retryDelayMs(attempt, retryAfterMs = null))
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
            delay(retryDelayMs(attempt, result.retryAfterMs))
        }
        throw (lastError ?: IOException("Request failed for ${request.url}"))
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

    private fun retryDelayMs(attempt: Int, retryAfterMs: Long?): Long {
        val baseMs = retryAfterMs ?: (BASE_RETRY_DELAY_MS * (1L shl attempt))
        val jitterMs = secureRandom.nextInt(RETRY_JITTER_MS + 1).toLong()
        return (baseMs + jitterMs).coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    /**
     * Generates a 16-character Client Playback Nonce (CPN) expected by Innertube player requests.
     */
    fun generateCpn(): String = buildString(16) {
        repeat(16) {
            append(CPN_ALPHABET[secureRandom.nextInt(CPN_ALPHABET.length)])
        }
    }

    /**
     * Clears the cached YouTube Music visitorData token so the next request fetches a fresh one.
     */
    fun invalidateVisitorData() {
        musicVisitorDataCache.invalidate()
    }

    /**
     * Returns a fresh YouTube Music visitorData token, cached in memory for up to 6 hours.
     */
    suspend fun getVisitorData(forceRefresh: Boolean = false): String? =
        musicVisitorDataCache.get(forceRefresh)

    /**
     * Clears the cached www.youtube.com visitorData token so the next request fetches a fresh one.
     */
    fun invalidateYoutubeVisitorData() {
        youtubeVisitorDataCache.invalidate()
    }

    /**
     * Returns a fresh www.youtube.com visitorData token, cached in memory for up to 6 hours.
     */
    suspend fun getYoutubeVisitorData(forceRefresh: Boolean = false): String? =
        youtubeVisitorDataCache.get(forceRefresh)

    internal const val musicResponsiveListItemRendererMask = "musicResponsiveListItemRenderer(flexColumns,fixedColumns,thumbnail,navigationEndpoint,customIndexColumn)"
    internal const val musicTwoRowItemRendererMask = "musicTwoRowItemRenderer(thumbnailRenderer,title,subtitle,navigationEndpoint)"
    const val playlistPanelVideoRendererMask = "playlistPanelVideoRenderer(title,navigationEndpoint,longBylineText,shortBylineText,thumbnail,lengthText)"

    data class Info<T : NavigationEndpoint.Endpoint>(
        val name: String?,
        val endpoint: T?
    ) {
        companion object {
            inline fun <reified E : NavigationEndpoint.Endpoint> from(run: Runs.Run): Info<E> =
                Info(
                    name = run.text,
                    endpoint = run.navigationEndpoint?.endpoint as? E
                )

            fun fromBrowse(run: Runs.Run): Info<NavigationEndpoint.Endpoint.Browse> = from(run)

            fun fromWatch(run: Runs.Run): Info<NavigationEndpoint.Endpoint.Watch> = from(run)
        }
    }

    @JvmInline
    value class SearchFilter(val value: String) {
        companion object {
            val Song = SearchFilter("EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D")
            val Video = SearchFilter("EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D")
            val Album = SearchFilter("EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D")
            val Artist = SearchFilter("EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D")
            val CommunityPlaylist = SearchFilter("EgeKAQQoAEABagoQAxAEEAoQCRAF")
            val FeaturedPlaylist = SearchFilter("EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D")
        }
    }

    sealed class Item {
        abstract val thumbnail: Thumbnail?
        abstract val key: String
    }

    data class SongItem(
        val info: Info<NavigationEndpoint.Endpoint.Watch>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val album: Info<NavigationEndpoint.Endpoint.Browse>?,
        val durationText: String?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info?.endpoint?.videoId.orEmpty()

        companion object
    }

    data class VideoItem(
        val info: Info<NavigationEndpoint.Endpoint.Watch>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val viewsText: String?,
        val durationText: String?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info?.endpoint?.videoId.orEmpty()

        val isOfficialMusicVideo: Boolean
            get() = info
                ?.endpoint
                ?.watchEndpointMusicSupportedConfigs
                ?.watchEndpointMusicConfig
                ?.musicVideoType == "MUSIC_VIDEO_TYPE_OMV"

        val isUserGeneratedContent: Boolean
            get() = info
                ?.endpoint
                ?.watchEndpointMusicSupportedConfigs
                ?.watchEndpointMusicConfig
                ?.musicVideoType == "MUSIC_VIDEO_TYPE_UGC"

        companion object
    }

    data class AlbumItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val year: String?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info?.endpoint?.browseId.orEmpty()

        companion object
    }

    data class ArtistItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val subscribersCountText: String?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info?.endpoint?.browseId.orEmpty()

        companion object
    }

    data class PlaylistItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val channel: Info<NavigationEndpoint.Endpoint.Browse>?,
        val songCount: Int?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info?.endpoint?.browseId.orEmpty()

        companion object
    }

    data class ArtistPage(
        val name: String?,
        val description: String?,
        val thumbnail: Thumbnail?,
        val shuffleEndpoint: NavigationEndpoint.Endpoint.Watch?,
        val radioEndpoint: NavigationEndpoint.Endpoint.Watch?,
        val songs: List<SongItem>?,
        val songsEndpoint: NavigationEndpoint.Endpoint.Browse?,
        val albums: List<AlbumItem>?,
        val albumsEndpoint: NavigationEndpoint.Endpoint.Browse?,
        val singles: List<AlbumItem>?,
        val singlesEndpoint: NavigationEndpoint.Endpoint.Browse?,
    )

    data class PlaylistOrAlbumPage(
        val title: String?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val year: String?,
        val thumbnail: Thumbnail?,
        val url: String?,
        val songsPage: ItemsPage<SongItem>?,
        val otherVersions: List<AlbumItem>?
    )

    data class NextPage(
        val itemsPage: ItemsPage<SongItem>?,
        val playlistId: String?,
        val params: String? = null,
        val playlistSetVideoId: String? = null
    )

    data class RelatedPage(
        val songs: List<SongItem>? = null,
        val playlists: List<PlaylistItem>? = null,
        val albums: List<AlbumItem>? = null,
        val artists: List<ArtistItem>? = null,
    )

    data class ItemsPage<T : Item>(
        val items: List<T>?,
        val continuation: String?
    )
}
