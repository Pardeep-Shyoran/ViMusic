import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.Context
import it.vfsfitvnm.innertube.models.PlayerResponse
import it.vfsfitvnm.innertube.models.bodies.PlayerBody
import it.vfsfitvnm.innertube.requests.player
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

class Test {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Test
    fun `highestQualityFormat ignores ciphered formats without url and prefers 251 then 140`() {
        val cipheredOnly = PlayerResponse.StreamingData(
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 251,
                    mimeType = "audio/webm; codecs=\"opus\"",
                    bitrate = 160000,
                    signatureCipher = "s=abc&sp=sig&url=https://example.com"
                ),
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 140,
                    mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
                    bitrate = 128000,
                    url = "https://example.com/140"
                ),
            )
        )
        assertEquals(140, cipheredOnly.highestQualityFormat?.itag)

        val bothPlayable = PlayerResponse.StreamingData(
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 140,
                    mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
                    bitrate = 128000,
                    url = "https://example.com/140"
                ),
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 251,
                    mimeType = "audio/webm; codecs=\"opus\"",
                    bitrate = 160000,
                    url = "https://example.com/251"
                ),
            )
        )
        assertEquals(251, bothPlayable.highestQualityFormat?.itag)

        val noPlayableUrl = PlayerResponse.StreamingData(
            adaptiveFormats = listOf(
                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = 251,
                    mimeType = "audio/webm; codecs=\"opus\"",
                    signatureCipher = "s=abc"
                )
            )
        )
        assertNull(noPlayableUrl.highestQualityFormat)
    }

    @Test
    fun `playerBody serializes modern context without transient clientId`() {
        val body = PlayerBody(
            context = Context.DefaultAndroidVR.withVisitorData("TEST_VISITOR"),
            videoId = "dQw4w9WgXcQ",
            cpn = Innertube.generateCpn(),
        )
        val encoded = json.encodeToString(body)
        assertTrue(encoded.contains("\"clientName\":\"ANDROID_VR\""))
        assertTrue(encoded.contains("\"visitorData\":\"TEST_VISITOR\""))
        assertTrue(encoded.contains("\"contentCheckOk\":true"))
        assertFalse(encoded.contains("clientId"))
        assertEquals(16, body.cpn?.length)
    }

    @Ignore("Live network smoke test - run manually with internet access")
    @Test
    fun `live stream resolution succeeds`() = runBlocking {
        val result = Innertube.player(PlayerBody(videoId = "J7p4bzqLvCw"))
        assertNotNull(result)
        val response = result!!.getOrThrow()
        assertEquals("OK", response.playabilityStatus?.status)
        assertNotNull(response.streamingData?.highestQualityFormat?.url)
    }
}
