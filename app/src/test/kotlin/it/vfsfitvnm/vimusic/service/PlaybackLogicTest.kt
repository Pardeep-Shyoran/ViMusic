package it.vfsfitvnm.vimusic.service

import androidx.media3.common.PlaybackException
import it.vfsfitvnm.vimusic.extractor.NewPipeDownloader
import it.vfsfitvnm.vimusic.extractor.NewPipeExtractorClient
import it.vfsfitvnm.vimusic.extractor.extractYouTubeVideoId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import java.util.concurrent.atomic.AtomicLong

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
            validateYoutubeStreamingUrl("file:///etc/passwd")
        }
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

    private fun assertThrowsIOException(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IOException")
        } catch (_: IOException) {
            // Expected
        }
    }
}
