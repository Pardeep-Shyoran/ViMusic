package it.vfsfitvnm.innertube

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.compression.brotli
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.HttpRequestPipeline
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.AttributeKey
import it.vfsfitvnm.innertube.models.Context
import it.vfsfitvnm.innertube.models.NavigationEndpoint
import it.vfsfitvnm.innertube.models.Runs
import it.vfsfitvnm.innertube.models.Thumbnail
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

object Innertube {
    internal val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(16, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val omitMusicOriginHeadersKey = AttributeKey<Boolean>("OmitMusicOriginHeaders")

    val client = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient
        }

        expectSuccess = true

        install(ContentNegotiation) {
            @OptIn(ExperimentalSerializationApi::class)
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            })
        }

        install(ContentEncoding) {
            brotli()
            gzip()
            deflate()
        }

        defaultRequest {
            url(scheme = "https", host = "music.youtube.com") {
                headers.append(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                headers.append(HttpHeaders.UserAgent, Context.DefaultWeb.client.userAgent!!)
                headers.append("X-Goog-Api-Key", "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8")
                headers.append("Origin", "https://music.youtube.com")
                headers.append("Referer", "https://music.youtube.com/")
                parameters.append("prettyPrint", "false")
            }
        }
    }.apply {
        requestPipeline.intercept(HttpRequestPipeline.State) {
            if (context.attributes.getOrNull(omitMusicOriginHeadersKey) == true) {
                context.headers.remove("Origin")
                context.headers.remove("Referer")
            }
        }
    }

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

                val fetched = runCatching {
                    client.post(visitorIdUrl) {
                        if ("prettyPrint" !in url.parameters) {
                            url.parameters.append("prettyPrint", "false")
                        }
                        applyClientContext(context)
                        if (omitMusicOrigin) {
                            attributes.put(omitMusicOriginHeadersKey, true)
                        }
                        setBody(VisitorIdRequest(context))
                    }.body<VisitorIdResponse>().responseContext?.visitorData
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: runCatching {
                    val html = client.get(swJsDataUrl) {
                        context.client.userAgent?.let {
                            headers.remove(HttpHeaders.UserAgent)
                            header(HttpHeaders.UserAgent, it)
                        }
                        if (omitMusicOrigin) {
                            headers.remove("Origin")
                            headers.remove("Referer")
                            attributes.put(omitMusicOriginHeadersKey, true)
                        }
                    }.bodyAsText()
                    VISITOR_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)
                }.getOrNull()?.takeIf { it.isNotBlank() }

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

    internal fun HttpRequestBuilder.applyClientContext(context: Context) {
        context.client.userAgent?.let {
            headers.remove(HttpHeaders.UserAgent)
            header(HttpHeaders.UserAgent, it)
        }
        headers.remove("X-YouTube-Client-Name")
        context.client.clientId?.let {
            header("X-YouTube-Client-Name", it.toString())
        }
        headers.remove("X-YouTube-Client-Version")
        header("X-YouTube-Client-Version", context.client.clientVersion)
        headers.remove("X-Goog-Visitor-Id")
        context.client.visitorData?.let {
            header("X-Goog-Visitor-Id", it)
        }
        if (context.client.clientName != Context.DefaultWeb.client.clientName) {
            headers.remove("Origin")
            headers.remove("Referer")
            attributes.put(omitMusicOriginHeadersKey, true)
        } else {
            attributes.remove(omitMusicOriginHeadersKey)
        }
    }

    internal const val musicResponsiveListItemRendererMask = "musicResponsiveListItemRenderer(flexColumns,fixedColumns,thumbnail,navigationEndpoint)"
    internal const val musicTwoRowItemRendererMask = "musicTwoRowItemRenderer(thumbnailRenderer,title,subtitle,navigationEndpoint)"
    const val playlistPanelVideoRendererMask = "playlistPanelVideoRenderer(title,navigationEndpoint,longBylineText,shortBylineText,thumbnail,lengthText)"

    internal fun HttpRequestBuilder.mask(value: String = "*") =
        header("X-Goog-FieldMask", value)

    data class Info<T : NavigationEndpoint.Endpoint>(
        val name: String?,
        val endpoint: T?
    ) {
        @Suppress("UNCHECKED_CAST")
        constructor(run: Runs.Run) : this(
            name = run.text,
            endpoint = run.navigationEndpoint?.endpoint as T?
        )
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
        override val key get() = info!!.endpoint!!.videoId!!

        companion object
    }

    data class VideoItem(
        val info: Info<NavigationEndpoint.Endpoint.Watch>?,
        val authors: List<Info<NavigationEndpoint.Endpoint.Browse>>?,
        val viewsText: String?,
        val durationText: String?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info!!.endpoint!!.videoId!!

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
        override val key get() = info!!.endpoint!!.browseId!!

        companion object
    }

    data class ArtistItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val subscribersCountText: String?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info!!.endpoint!!.browseId!!

        companion object
    }

    data class PlaylistItem(
        val info: Info<NavigationEndpoint.Endpoint.Browse>?,
        val channel: Info<NavigationEndpoint.Endpoint.Browse>?,
        val songCount: Int?,
        override val thumbnail: Thumbnail?
    ) : Item() {
        override val key get() = info!!.endpoint!!.browseId!!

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
