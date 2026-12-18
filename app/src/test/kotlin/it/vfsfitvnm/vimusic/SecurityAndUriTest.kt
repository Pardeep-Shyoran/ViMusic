package it.vfsfitvnm.vimusic

import it.vfsfitvnm.vimusic.service.isCallerAllowedByDigest
import it.vfsfitvnm.vimusic.service.parseAllowedMediaBrowserCallers
import it.vfsfitvnm.vimusic.service.sha256Hex
import it.vfsfitvnm.vimusic.ui.screens.player.classifyPlaybackError
import it.vfsfitvnm.vimusic.ui.screens.settings.validateGitHubReleaseUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

class SecurityAndUriTest {
    @Test
    fun `validateYouTubeHttpsUrl allows valid https YouTube URLs and rejects unsafe schemes or hosts`() {
        assertEquals(
            "https://music.youtube.com/playlist?list=PL12345",
            validateYouTubeHttpsUrl("https://music.youtube.com/playlist?list=PL12345")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            validateYouTubeHttpsUrl("  https://www.youtube.com/watch?v=dQw4w9WgXcQ  ")
        )
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ",
            validateYouTubeHttpsUrl("https://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            "https://m.youtube.com/channel/UC12345",
            validateYouTubeHttpsUrl("https://m.youtube.com/channel/UC12345")
        )

        assertNull(validateYouTubeHttpsUrl(null))
        assertNull(validateYouTubeHttpsUrl(""))
        assertNull(validateYouTubeHttpsUrl("   "))
        assertNull(validateYouTubeHttpsUrl("http://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(validateYouTubeHttpsUrl("javascript:alert(1)"))
        assertNull(validateYouTubeHttpsUrl("file:///etc/passwd"))
        assertNull(validateYouTubeHttpsUrl("intent://youtube.com/watch?v=123#Intent;scheme=https;end"))
        assertNull(validateYouTubeHttpsUrl("https://evil.com/watch?v=dQw4w9WgXcQ"))
        assertNull(validateYouTubeHttpsUrl("https://youtube.com.evil.com/watch?v=dQw4w9WgXcQ"))
        assertNull(validateYouTubeHttpsUrl("https://user@youtube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun `validateYouTubePlaylistOrChannelId accepts safe IDs and rejects traversal or injection`() {
        assertEquals("PL_abc-123", validateYouTubePlaylistOrChannelId("PL_abc-123"))
        assertEquals("OLAK5uy_xyz987", validateYouTubePlaylistOrChannelId("  OLAK5uy_xyz987 "))
        assertEquals("UC1234567890", validateYouTubePlaylistOrChannelId("UC1234567890"))

        assertNull(validateYouTubePlaylistOrChannelId(null))
        assertNull(validateYouTubePlaylistOrChannelId(""))
        assertNull(validateYouTubePlaylistOrChannelId("../evil"))
        assertNull(validateYouTubePlaylistOrChannelId("abc/def"))
        assertNull(validateYouTubePlaylistOrChannelId("abc?extra=1"))
        assertNull(validateYouTubePlaylistOrChannelId("a"))
    }

    @Test
    fun `validateGitHubReleaseUrl allows release HTML pages and blocks apk or untrusted URLs`() {
        val fallback = "https://github.com/Pardeep-Shyoran/ViMusic/releases"

        assertEquals(
            "https://github.com/Pardeep-Shyoran/ViMusic/releases/tag/v1.0.0",
            validateGitHubReleaseUrl("https://github.com/Pardeep-Shyoran/ViMusic/releases/tag/v1.0.0")
        )

        assertEquals(
            fallback,
            validateGitHubReleaseUrl("https://github.com/Pardeep-Shyoran/ViMusic/releases/download/v1.0.0/ViMusic.apk")
        )
        assertEquals(
            fallback,
            validateGitHubReleaseUrl("http://github.com/Pardeep-Shyoran/ViMusic/releases/tag/v1.0.0")
        )
        assertEquals(
            fallback,
            validateGitHubReleaseUrl("https://github.com/other/repo/releases/tag/v1.0.0")
        )
        assertEquals(
            fallback,
            validateGitHubReleaseUrl("https://user@github.com/Pardeep-Shyoran/ViMusic/releases")
        )
        assertEquals(fallback, validateGitHubReleaseUrl("https://evil.com/ViMusic.apk"))
        assertEquals(fallback, validateGitHubReleaseUrl(""))
        assertEquals(fallback, validateGitHubReleaseUrl(null))
    }

    @Test
    fun `sha256Hex and isCallerAllowedByDigest enforce package ownership and digest matching`() {
        val certBytes = "sample-signing-cert".toByteArray()
        val digest = sha256Hex(certBytes)
        assertEquals(64, digest.length)

        val allowed = mapOf(
            "com.google.android.projection.gearhead" to setOf(digest)
        )

        assertTrue(
            isCallerAllowedByDigest(
                packageName = "com.google.android.projection.gearhead",
                packagesForUid = arrayOf("com.google.android.projection.gearhead"),
                signingCertDigests = listOf(digest.uppercase()),
                allowedCallers = allowed
            )
        )

        // Spoofed package name not owned by caller UID
        assertFalse(
            isCallerAllowedByDigest(
                packageName = "com.google.android.projection.gearhead",
                packagesForUid = arrayOf("com.evil.spoofed"),
                signingCertDigests = listOf(digest),
                allowedCallers = allowed
            )
        )

        // Null packagesForUid
        assertFalse(
            isCallerAllowedByDigest(
                packageName = "com.google.android.projection.gearhead",
                packagesForUid = null,
                signingCertDigests = listOf(digest),
                allowedCallers = allowed
            )
        )

        // Wrong signing certificate digest
        assertFalse(
            isCallerAllowedByDigest(
                packageName = "com.google.android.projection.gearhead",
                packagesForUid = arrayOf("com.google.android.projection.gearhead"),
                signingCertDigests = listOf("0".repeat(64)),
                allowedCallers = allowed
            )
        )

        // Unlisted package
        assertFalse(
            isCallerAllowedByDigest(
                packageName = "com.unknown.app",
                packagesForUid = arrayOf("com.unknown.app"),
                signingCertDigests = listOf(digest),
                allowedCallers = allowed
            )
        )
    }

    @Test
    fun `parseAllowedMediaBrowserCallers parses and normalizes sha256 certificate entries`() {
        val validDigest = "FD:B0:0C:43:DB:DE:8B:51:CB:31:2A:A8:1D:3B:5F:A1:77:13:AD:B9:4B:28:F5:98:D7:7F:8E:B8:9D:AC:EE:DF"
        val entries = listOf(
            mapOf("package" to "com.google.android.projection.gearhead", "sha256" to validDigest),
            mapOf("package" to "com.invalid.short", "sha256" to "abcd"),
            mapOf("package" to "com.invalid.hex", "sha256" to "z".repeat(64))
        )

        var index = -1
        val parser = Proxy.newProxyInstance(
            XmlPullParser::class.java.classLoader,
            arrayOf(XmlPullParser::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getEventType" -> when {
                    index < 0 -> XmlPullParser.START_DOCUMENT
                    index < entries.size -> XmlPullParser.START_TAG
                    else -> XmlPullParser.END_DOCUMENT
                }
                "next" -> {
                    index++
                    if (index < entries.size) XmlPullParser.START_TAG else XmlPullParser.END_DOCUMENT
                }
                "getName" -> "signing_certificate"
                "getAttributeValue" -> {
                    val attrName = args?.getOrNull(1) as? String
                    entries.getOrNull(index)?.get(attrName)
                }
                else -> null
            }
        } as XmlPullParser

        val parsed = parseAllowedMediaBrowserCallers(parser)
        assertEquals(
            setOf("fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf"),
            parsed["com.google.android.projection.gearhead"]
        )
        assertNull(parsed["com.invalid.short"])
        assertNull(parsed["com.invalid.hex"])
    }

    @Test
    fun `classifyPlaybackError classifies network, timeout, io, and nested causes with diagnostics`() {
        val dnsError = classifyPlaybackError(RuntimeException("outer", UnknownHostException("music.youtube.com")))
        assertEquals("Network Error", dnsError.category)
        assertNotNull(dnsError.diagnosticDetail)
        assertTrue(dnsError.diagnosticDetail!!.contains("UnknownHostException"))

        val unresolvedError = classifyPlaybackError(UnresolvedAddressException())
        assertEquals("Network Error", unresolvedError.category)

        val timeoutError = classifyPlaybackError(SocketTimeoutException("read timed out"))
        assertEquals("Connection Timeout", timeoutError.category)
        assertTrue(timeoutError.diagnosticDetail!!.contains("SocketTimeoutException"))

        val ioError = classifyPlaybackError(IOException("stream reset"))
        assertEquals("Network Streaming Error", ioError.category)

        val unknownError = classifyPlaybackError(IllegalStateException("unexpected state"))
        assertEquals("Playback Error", unknownError.category)
        assertTrue(unknownError.diagnosticDetail!!.contains("IllegalStateException"))
    }
}
