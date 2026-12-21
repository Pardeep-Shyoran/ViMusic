@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.NavigationEndpoint
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.extractor.NewPipeDownloader
import com.pardeepshyoran.vimusic.extractor.NewPipeExtractorClient
import com.pardeepshyoran.vimusic.extractor.PoTokenCallbackState
import com.pardeepshyoran.vimusic.extractor.PoTokenException
import com.pardeepshyoran.vimusic.extractor.extractYouTubeVideoId
import com.pardeepshyoran.vimusic.utils.YouTubeRadio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

class PlaybackLogicTest {

    @Test
    fun `extractYouTubeVideoId normalizes valid IDs and URLs`() {
        val expected = "dQw4w9WgXcQ"
        assertEquals(expected, extractYouTubeVideoId(expected))
        assertEquals(expected, extractYouTubeVideoId("  $expected  "))
        assertEquals(expected, extractYouTubeVideoId("https://www.youtube.com/watch?v=$expected&list=PL123"))
        assertEquals(expected, extractYouTubeVideoId("https://music.youtube.com/watch?v=$expected"))
        assertEquals(expected, extractYouTubeVideoId("https://youtu.be/$expected?si=abc"))
        assertEquals(expected, extractYouTubeVideoId("https://www.youtube.com/shorts/$expected"))
        assertEquals(expected, extractYouTubeVideoId("https://www.youtube.com/embed/$expected?autoplay=1"))
        assertEquals(expected, extractYouTubeVideoId("https://www.youtube.com/live/$expected"))
    }

    @Test
    fun `extractYouTubeVideoId rejects invalid IDs and foreign hosts`() {
        assertNull(extractYouTubeVideoId(null))
        assertNull(extractYouTubeVideoId(""))
        assertNull(extractYouTubeVideoId("short"))
        assertNull(extractYouTubeVideoId("https://evil.example/watch?v=dQw4w9WgXcQ"))
        assertNull(extractYouTubeVideoId("https://notyoutube.com/dQw4w9WgXcQ"))
        assertNull(extractYouTubeVideoId("https://www.youtube.com/watch?v=invalid"))
    }

    @Test
    fun `validateYoutubeStreamingUrl enforces https and allowed YouTube or Googlevideo hosts`() {
        val validGoogleVideo = "https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?itag=251"
        assertEquals(validGoogleVideo, validateYoutubeStreamingUrl(validGoogleVideo))
        assertEquals(
            "https://www.youtube.com/api/manifest/dash",
            validateYoutubeStreamingUrl("https://www.youtube.com/api/manifest/dash")
        )

        assertThrowsIOException {
            validateYoutubeStreamingUrl("http://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback")
        }
        assertThrowsIOException {
            validateYoutubeStreamingUrl("https://attacker.example/videoplayback")
        }
        assertThrowsIOException {
            validateYoutubeStreamingUrl("https://user:pass@rr1.googlevideo.com/videoplayback")
        }
        assertThrowsIOException {
            validateYoutubeStreamingUrl("https://@googlevideo.com/videoplayback")
        }
        assertThrowsIOException {
            validateYoutubeStreamingUrl("https://rr1.googlevideo.com:443@evil.example/videoplayback")
        }
        assertThrowsIOException {
            validateYoutubeStreamingUrl("file:///etc/passwd")
        }
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?q=caf%C3%A9",
            validateYoutubeStreamingUrl("https://rr1.googlevideo.com/videoplayback?q=café")
        )
    }

    @Test
    fun `YoutubeRedirectValidationInterceptor enforces allowlist, hop limit, and header stripping`() {
        val seenHosts = mutableListOf<String>()
        val seenHeaders = mutableListOf<Pair<String?, String?>>()
        val allowedClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(YoutubeRedirectValidationInterceptor())
            .addInterceptor { chain ->
                val req = chain.request()
                seenHosts += req.url.host
                seenHeaders += req.header("Origin") to req.header("Authorization")
                if (req.url.host == "rr1.googlevideo.com") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://rr2.googlevideo.com/videoplayback?itag=251")
                        .body("".toResponseBody(null))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("ok".toResponseBody(null))
                        .build()
                }
            }
            .build()

        val initialRequest = Request.Builder()
            .url("https://rr1.googlevideo.com/videoplayback?itag=251")
            .header("Origin", "https://www.youtube.com")
            .header("Referer", "https://www.youtube.com")
            .header("Authorization", "Bearer secret")
            .build()

        allowedClient.newCall(initialRequest).execute().use { response ->
            assertEquals(200, response.code)
        }
        assertEquals(listOf("rr1.googlevideo.com", "rr2.googlevideo.com"), seenHosts)
        assertEquals("https://www.youtube.com" to "Bearer secret", seenHeaders[0])
        assertEquals("https://www.youtube.com" to null, seenHeaders[1])

        val blockedTargetReached = AtomicBoolean(false)
        val blockedClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(YoutubeRedirectValidationInterceptor())
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.host != "rr1.googlevideo.com") {
                    blockedTargetReached.set(true)
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "https://evil.example/steal")
                    .body("".toResponseBody(null))
                    .build()
            }
            .build()

        assertThrowsIOException {
            blockedClient.newCall(
                Request.Builder().url("https://rr1.googlevideo.com/videoplayback").build()
            ).execute()
        }
        assertFalse(blockedTargetReached.get())

        val tooManyRedirectsClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(YoutubeRedirectValidationInterceptor(maxRedirects = 5))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "https://rr1.googlevideo.com/videoplayback?hop=next")
                    .body("".toResponseBody(null))
                    .build()
            }
            .build()

        assertThrowsIOException {
            tooManyRedirectsClient.newCall(
                Request.Builder().url("https://rr1.googlevideo.com/videoplayback").build()
            ).execute()
        }

        val strippedOrigins = mutableListOf<Pair<String?, String?>>()
        val stripAwayClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(YoutubeRedirectValidationInterceptor(urlValidator = { it }))
            .addInterceptor { chain ->
                val req = chain.request()
                strippedOrigins += req.header("Origin") to req.header("Referer")
                if (req.url.host == "rr1.googlevideo.com") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://cdn.example.com/audio")
                        .body("".toResponseBody(null))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("ok".toResponseBody(null))
                        .build()
                }
            }
            .build()

        stripAwayClient.newCall(
            Request.Builder()
                .url("https://rr1.googlevideo.com/videoplayback")
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com")
                .build()
        ).execute().use { assertEquals(200, it.code) }
        assertEquals("https://www.youtube.com" to "https://www.youtube.com", strippedOrigins[0])
        assertEquals(null to null, strippedOrigins[1])
    }

    @Test
    fun `buildYoutubeRequestUrl appends rn parameter once on videoplayback URLs`() {
        val counter = AtomicLong(0L)
        val first = buildYoutubeRequestUrl(
            originalUrl = "https://rr1.googlevideo.com/videoplayback?itag=251",
            rnParameterEnabled = true,
            requestNumberProvider = counter::getAndIncrement
        )
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=251&rn=0", first)

        val second = buildYoutubeRequestUrl(
            originalUrl = first,
            rnParameterEnabled = true,
            requestNumberProvider = counter::getAndIncrement
        )
        assertEquals(first, second)
    }

    @Test
    fun `buildYoutubeRequestHeaders applies web and VisionOS headers conditionally`() {
        val webHeaders = buildYoutubeRequestHeaders(
            requestUrl = "https://rr1.googlevideo.com/videoplayback?c=WEB",
            isVisionOsStream = false,
            isWebStream = true,
            originalHeaders = emptyMap()
        )
        assertEquals("https://www.youtube.com", webHeaders["Origin"])
        assertEquals("https://www.youtube.com", webHeaders["Referer"])
        assertEquals("empty", webHeaders["Sec-Fetch-Dest"])
        assertEquals("cors", webHeaders["Sec-Fetch-Mode"])
        assertEquals("cross-site", webHeaders["Sec-Fetch-Site"])
        assertEquals("trailers", webHeaders["TE"])
        assertEquals("identity", webHeaders["Accept-Encoding"])
        assertEquals(NewPipeDownloader.USER_AGENT, webHeaders["User-Agent"])

        val visionHeaders = buildYoutubeRequestHeaders(
            requestUrl = "https://rr1.googlevideo.com/videoplayback?c=VISIONOS",
            isVisionOsStream = true,
            isWebStream = false,
            originalHeaders = emptyMap(),
            visionOsUserAgentProvider = { "com.google.visionos.youtube/1.0" }
        )
        assertNull(visionHeaders["Origin"])
        assertEquals("com.google.visionos.youtube/1.0", visionHeaders["User-Agent"])
        assertEquals("trailers", visionHeaders["TE"])
        assertEquals("identity", visionHeaders["Accept-Encoding"])
    }

    @Test
    fun `PlaybackRetryController steps through 500ms, 1500ms, 3000ms for recoverable errors`() {
        val controller = PlaybackRetryController()
        val cause = UnknownHostException("offline")
        val errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED

        assertEquals(500L, controller.nextPlanOrNull("id1", cause, errorCode)?.delayMs)
        assertEquals(1500L, controller.nextPlanOrNull("id1", cause, errorCode)?.delayMs)
        assertEquals(3000L, controller.nextPlanOrNull("id1", cause, errorCode)?.delayMs)
        assertNull(controller.nextPlanOrNull("id1", cause, errorCode))

        controller.reset("id1")
        assertEquals(500L, controller.nextPlanOrNull("id1", cause, errorCode)?.delayMs)
    }

    @Test
    fun `isRecoverablePlaybackFailure and isRecoverableHttpStatus classify errors properly`() {
        assertTrue(isRecoverableHttpStatus(403))
        assertTrue(isRecoverableHttpStatus(408))
        assertTrue(isRecoverableHttpStatus(416))
        assertTrue(isRecoverableHttpStatus(429))
        assertTrue(isRecoverableHttpStatus(500))
        assertTrue(isRecoverableHttpStatus(503))
        assertFalse(isRecoverableHttpStatus(404))

        assertTrue(
            isRecoverablePlaybackFailure(
                error = UnknownHostException("offline"),
                errorCode = PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            )
        )
        assertTrue(
            isRecoverablePlaybackFailure(
                error = UnresolvedAddressException(),
                errorCode = PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            )
        )
        assertTrue(
            isRecoverablePlaybackFailure(
                error = ParsingException("bad"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertTrue(
            isRecoverablePlaybackFailure(
                error = ExtractionException("extract"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertTrue(
            isRecoverablePlaybackFailure(
                error = null,
                errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            )
        )
        assertTrue(
            isRecoverablePlaybackFailure(
                error = null,
                errorCode = PlaybackException.ERROR_CODE_UNSPECIFIED,
                message = "Unknown playback error"
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = ContentNotAvailableException("deleted"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = ReCaptchaException("captcha", "https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = IOException(
                    "wrapped",
                    ReCaptchaException("captcha", "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
                ),
                errorCode = PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = AgeRestrictedContentException("age restricted"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = GeographicRestrictionException("geo restricted"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = PaidContentException("paid"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = PrivateContentException("private"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = IllegalStateException("restricted"),
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = null,
                errorCode = PlaybackException.ERROR_CODE_REMOTE_ERROR
            )
        )

        val spec = allocateDummyDataSpec()
        assertTrue(
            isRecoverablePlaybackFailure(
                error = HttpDataSource.InvalidResponseCodeException(403, null, null, emptyMap(), spec, ByteArray(0)),
                errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            )
        )
        assertFalse(
            isRecoverablePlaybackFailure(
                error = HttpDataSource.InvalidResponseCodeException(404, null, null, emptyMap(), spec, ByteArray(0)),
                errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            )
        )
    }

    @Test
    fun `http3 StreamState, transport failure predicates, and DNS fallback work when HTTP3 is enabled`() {
        if (!BuildConfig.HTTP3_ENABLED) return

        val downloaderKt = Class.forName("com.pardeepshyoran.vimusic.service.KatHttp3DownloaderKt")
        val isTransportFailure = downloaderKt.getMethod("isHttp3TransportFailure", Throwable::class.java)
        fun checkTransportFailure(error: Throwable): Boolean = isTransportFailure.invoke(null, error) as Boolean

        assertTrue(checkTransportFailure(ConnectException("ECONNREFUSED")))
        assertTrue(checkTransportFailure(NoRouteToHostException("EHOSTUNREACH")))
        assertTrue(checkTransportFailure(SocketException("Connection reset")))
        assertTrue(checkTransportFailure(IOException("ECONNREFUSED")))
        assertTrue(checkTransportFailure(IOException("EHOSTUNREACH")))
        assertTrue(checkTransportFailure(IOException("ECONNRESET")))

        val nativeEx = Class.forName("dev.kathttp3.KatHttp3Exception\$Native")
            .getConstructor(Int::class.javaPrimitiveType)
        assertTrue(checkTransportFailure(nativeEx.newInstance(111) as Throwable))
        assertTrue(checkTransportFailure(nativeEx.newInstance(113) as Throwable))
        assertTrue(checkTransportFailure(nativeEx.newInstance(104) as Throwable))

        val closedEx = Class.forName("dev.kathttp3.KatHttp3Exception\$Closed")
            .getConstructor()
            .newInstance() as Throwable
        assertTrue(checkTransportFailure(closedEx))

        val networkLostEx = Class.forName("dev.kathttp3.KatHttp3Exception\$NetworkLost")
            .getConstructor()
            .newInstance() as Throwable
        assertTrue(checkTransportFailure(networkLostEx))

        val cancelledEx = Class.forName("dev.kathttp3.KatHttp3Exception\$Cancelled")
            .getConstructor()
            .newInstance() as Throwable
        assertFalse(checkTransportFailure(cancelledEx))

        val certEx = Class.forName("dev.kathttp3.CertificateVerificationException")
            .getConstructor(String::class.java)
            .newInstance("untrusted") as Throwable
        assertFalse(checkTransportFailure(certEx))
        assertFalse(checkTransportFailure(IOException("HTTP/3 returned 403")))

        val streamStateClass = Class.forName("com.pardeepshyoran.vimusic.service.KatHttp3MediaDataSource\$StreamState")
        val state = streamStateClass.getDeclaredConstructor().newInstance()
        val awaitHeaders = streamStateClass.getMethod(
            "awaitHeaders",
            Long::class.javaPrimitiveType,
            Continuation::class.java
        )
        val awaitFirstBody = streamStateClass.getMethod(
            "awaitFirstBody",
            Long::class.javaPrimitiveType,
            Continuation::class.java
        )
        val close = streamStateClass.getMethod("close")

        val doneLatch = CountDownLatch(1)
        var headersResult: Any? = "unset"
        thread {
            headersResult = runBlocking { invokeSuspend1(awaitHeaders, state, 5_000L) }
            doneLatch.countDown()
        }
        Thread.sleep(50L)
        close.invoke(state)
        assertTrue(doneLatch.await(1, TimeUnit.SECONDS))
        assertNull(headersResult)
        assertFalse(runBlocking { invokeSuspend1(awaitFirstBody, state, 5_000L) } as Boolean)

        val cancellableState = streamStateClass.getDeclaredConstructor().newInstance()
        runBlocking {
            val job = launch(Dispatchers.Default) {
                invokeSuspend1(awaitHeaders, cancellableState, 5_000L)
            }
            Thread.sleep(30L)
            job.cancel()
            withTimeout(1_000L) { job.join() }
        }

        val originPolicyClass = Class.forName("com.pardeepshyoran.vimusic.service.Http3OriginPolicy")
        val originPolicy = originPolicyClass.getField("INSTANCE").get(null)
        val parseAuthority = originPolicyClass.declaredMethods.first {
            it.name == "parseAuthority" || it.name.startsWith("parseAuthority\$")
        }.apply { isAccessible = true }
        assertEquals(null to 443, parseAuthority.invoke(originPolicy, ":443"))
        assertEquals("cdn.example.com" to 8443, parseAuthority.invoke(originPolicy, "cdn.example.com:8443"))
        assertEquals("[::1]" to 443, parseAuthority.invoke(originPolicy, "[::1]:443"))
        assertNull(parseAuthority.invoke(originPolicy, ":abc"))
        assertNull(parseAuthority.invoke(originPolicy, "cdn.example.com:notaport"))
        assertNull(parseAuthority.invoke(originPolicy, ":0"))
        assertNull(parseAuthority.invoke(originPolicy, ":70000"))
        assertNull(parseAuthority.invoke(originPolicy, "[::1]"))

        val resolverClass = Class.forName("com.pardeepshyoran.vimusic.service.AddressFamilyFallbackDnsResolver")
        val v4 = InetAddress.getByAddress("example.com", byteArrayOf(1, 2, 3, 4))
        val v6 = InetAddress.getByAddress(
            "example.com",
            byteArrayOf(0x20, 0x01, 0x0d, 0xb8.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)
        )
        val lookupFn: (String) -> Array<InetAddress> = { arrayOf(v6, v4) }
        val resolver = resolverClass.getDeclaredConstructor(Function1::class.java).newInstance(lookupFn)
        val lookupMethod = resolverClass.getMethod("lookup", String::class.java)
        @Suppress("UNCHECKED_CAST")
        val resolved = lookupMethod.invoke(resolver, "example.com") as List<InetAddress>
        assertEquals(listOf(v6, v4), resolved)
    }

    @Test
    fun `NewPipeDownloader resolveAddresses prefers IPv4 by index and falls back to IPv6`() {
        val v4a = InetAddress.getByAddress("example.com", byteArrayOf(1, 2, 3, 4))
        val v4b = InetAddress.getByAddress("example.com", byteArrayOf(5, 6, 7, 8))
        val v6 = InetAddress.getByAddress(
            "example.com",
            byteArrayOf(0x20, 0x01, 0x0d, 0xb8.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)
        )
        val lookup: (String) -> Array<InetAddress> = { arrayOf(v6, v4a, v4b) }

        assertEquals(listOf(v4a), NewPipeDownloader.resolveAddresses("example.com", 0, lookup))
        assertEquals(listOf(v4b), NewPipeDownloader.resolveAddresses("example.com", 1, lookup))
        assertEquals(listOf(v6), NewPipeDownloader.resolveAddresses("example.com", 2, lookup))
        assertEquals(listOf(v4a, v4b, v6), NewPipeDownloader.resolveAddresses("example.com", 3, lookup))
    }

    @Test
    fun `NewPipeExtractorClient selects preferred audio and muxed fallback streams`() {
        val webmItag = ItagItem.getItag(251).apply { setBitrate(160_000) }
        val webm = AudioStream.Builder()
            .setId("251")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=251", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(MediaFormat.WEBMA)
            .setAverageBitrate(160_000)
            .setItagItem(webmItag)
            .build()
        val m4aItag = ItagItem.getItag(140).apply { setBitrate(128_000) }
        val m4a = AudioStream.Builder()
            .setId("140")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=140", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(128_000)
            .setItagItem(m4aItag)
            .build()
        assertEquals(m4a, NewPipeExtractorClient.selectDefaultAudioStream(listOf(webm, m4a)))

        val muxedHighItag = ItagItem.getItag(22).apply { setBitrate(1_000_000) }
        val muxedHigh = VideoStream.Builder()
            .setId("22")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=22", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setIsVideoOnly(false)
            .setResolution("720p")
            .setItagItem(muxedHighItag)
            .build()
        val muxedLowItag = ItagItem.getItag(18).apply { setBitrate(500_000) }
        val muxedLow = VideoStream.Builder()
            .setId("18")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=18", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setIsVideoOnly(false)
            .setResolution("360p")
            .setItagItem(muxedLowItag)
            .build()
        assertEquals(muxedLow, NewPipeExtractorClient.selectDefaultMuxedVideoStream(listOf(muxedHigh, muxedLow)))
    }

    @Test
    fun `NewPipeExtractorClient ranks WEBMA_OPUS alongside WEBMA and allows live HLS or DASH streams`() {
        val mp3Itag = ItagItem.getItag(140).apply { setBitrate(320_000) }
        val mp3 = AudioStream.Builder()
            .setId("mp3")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=mp3", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(MediaFormat.MP3)
            .setAverageBitrate(320_000)
            .setItagItem(mp3Itag)
            .build()
        val webmItag = ItagItem.getItag(250).apply { setBitrate(128_000) }
        val webm = AudioStream.Builder()
            .setId("250")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=250", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(MediaFormat.WEBMA)
            .setAverageBitrate(128_000)
            .setItagItem(webmItag)
            .build()
        val webmOpusItag = ItagItem.getItag(251).apply { setBitrate(160_000) }
        val webmOpus = AudioStream.Builder()
            .setId("251")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=251", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(MediaFormat.WEBMA_OPUS)
            .setAverageBitrate(160_000)
            .setItagItem(webmOpusItag)
            .build()
        val m4aItag = ItagItem.getItag(140).apply { setBitrate(128_000) }
        val m4a = AudioStream.Builder()
            .setId("140")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=140", true)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(128_000)
            .setItagItem(m4aItag)
            .build()

        assertEquals(webmOpus, NewPipeExtractorClient.selectDefaultAudioStream(listOf(mp3, webm, webmOpus)))
        assertEquals(m4a, NewPipeExtractorClient.selectDefaultAudioStream(listOf(webmOpus, m4a)))

        val dashStream = AudioStream.Builder()
            .setId("dash-live")
            .setContent("https://manifest.googlevideo.com/api/manifest/dash/live", true)
            .setDeliveryMethod(DeliveryMethod.DASH)
            .setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(128_000)
            .setItagItem(m4aItag)
            .build()
        val hlsOpusStream = AudioStream.Builder()
            .setId("hls-opus")
            .setContent("https://manifest.googlevideo.com/api/manifest/hls_playlist/opus", true)
            .setDeliveryMethod(DeliveryMethod.HLS)
            .setMediaFormat(MediaFormat.OPUS)
            .setAverageBitrate(128_000)
            .setItagItem(webmOpusItag)
            .build()
        val hlsAacStream = AudioStream.Builder()
            .setId("hls-aac")
            .setContent("https://manifest.googlevideo.com/api/manifest/hls_playlist/aac", true)
            .setDeliveryMethod(DeliveryMethod.HLS)
            .setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(128_000)
            .setItagItem(m4aItag)
            .build()

        assertTrue(
            NewPipeExtractorClient.filterPlayableAudioStreams(
                listOf(dashStream, hlsOpusStream, hlsAacStream),
                allowLiveAdaptive = false
            ).isEmpty()
        )
        assertEquals(
            listOf(dashStream, hlsAacStream),
            NewPipeExtractorClient.filterPlayableAudioStreams(
                listOf(dashStream, hlsOpusStream, hlsAacStream),
                allowLiveAdaptive = true
            )
        )
    }

    @Test
    fun `YouTubeRadio breaks multi-step continuation cycles and respects seeded seenIds`() = runBlocking {
        fun song(id: String) = Innertube.SongItem(
            info = Innertube.Info(
                name = "Song $id",
                endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)
            ),
            authors = null,
            album = null,
            durationText = null,
            thumbnail = null
        )

        val radio = YouTubeRadio(videoId = "seed")
        radio.seedSeenIds(listOf("seed", "queued1"))
        val continuationRequests = mutableListOf<String>()

        val page1 = radio.processSongs(
            fetchNext = {
                Result.success(
                    Innertube.NextPage(
                        playlistId = "RDseed",
                        playlistSetVideoId = null,
                        params = null,
                        itemsPage = Innertube.ItemsPage(
                            items = listOf(song("seed"), song("queued1"), song("t1")),
                            continuation = "c1"
                        )
                    )
                )
            },
            fetchContinuation = { error("Unexpected continuation on first call") }
        )
        assertEquals(listOf("t1"), page1.map { it.key })

        val fetchContinuation: suspend (com.pardeepshyoran.innertube.models.bodies.ContinuationBody) -> Result<Innertube.ItemsPage<Innertube.SongItem>?> =
            { body ->
                continuationRequests += body.continuation
                when (body.continuation) {
                    "c1" -> Result.success(
                        Innertube.ItemsPage(
                            items = listOf(song("t1"), song("t2")),
                            continuation = "c2"
                        )
                    )
                    "c2" -> Result.success(
                        Innertube.ItemsPage(
                            items = listOf(song("t3")),
                            continuation = "c1"
                        )
                    )
                    else -> error("Unexpected continuation ${body.continuation}")
                }
            }

        val page2 = radio.processSongs(fetchContinuation = fetchContinuation)
        assertEquals(listOf("t2"), page2.map { it.key })

        val page3 = radio.processSongs(fetchContinuation = fetchContinuation)
        assertEquals(listOf("t3"), page3.map { it.key })

        val page4 = radio.processSongs(fetchContinuation = fetchContinuation)
        assertTrue(page4.isEmpty())
        assertEquals(listOf("c1", "c2"), continuationRequests)
    }

    @Test
    fun `PoTokenCallbackState ignores stale identifier callbacks and fails active latch on terminal error`() {
        val state = PoTokenCallbackState()
        val latch1 = state.begin("video-1")
        state.clear(latch1)

        val latch2 = state.begin("video-2")
        state.onResult("video-1", "stale-token")
        state.onError("video-1", PoTokenException("stale error"))
        assertEquals(1L, latch2.count)

        state.onResult("video-2", "fresh-token")
        assertEquals(0L, latch2.count)
        assertEquals("fresh-token", state.consumeResult(latch2))

        val latch3 = state.begin("video-3")
        state.failAll(PoTokenException("WebView render process gone"))
        assertEquals(0L, latch3.count)
        try {
            state.consumeResult(latch3)
            throw AssertionError("Expected PoTokenException")
        } catch (error: PoTokenException) {
            assertTrue(error.message.orEmpty().contains("render process gone"))
        }
    }

    private suspend fun invokeSuspend1(method: Method, target: Any, arg: Any?): Any? =
        suspendCoroutineUninterceptedOrReturn { cont ->
            try {
                method.invoke(target, arg, cont)
            } catch (error: InvocationTargetException) {
                throw error.targetException ?: error
            }
        }

    private fun allocateDummyDataSpec(): DataSpec {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val allocateInstance = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return allocateInstance.invoke(unsafe, DataSpec::class.java) as DataSpec
    }

    private fun assertThrowsIOException(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IOException")
        } catch (_: IOException) {
            // Expected
        }
    }
}
