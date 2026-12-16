package it.vfsfitvnm.innertube.extractor

import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.Context
import it.vfsfitvnm.innertube.models.PlayerResponse
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

internal object NewPipeBridge {
    private val initLock = Any()
    private val defaultLocalization = Localization("en", "US")

    fun ensureInitialized() {
        if (NewPipe.getDownloader() != null) return
        synchronized(initLock) {
            if (NewPipe.getDownloader() == null) {
                NewPipe.init(OkHttpDownloader(Innertube.okHttpClient), defaultLocalization)
            }
        }
    }

    fun resolveAudioPlayerResponse(videoId: String): PlayerResponse? {
        ensureInitialized()

        val streamInfo = StreamInfo.getInfo(
            ServiceList.YouTube,
            "https://www.youtube.com/watch?v=$videoId"
        )

        val formats = streamInfo.audioStreams
            .asSequence()
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
            .map { audio ->
                val mimeType = audio.format?.mimeType ?: "audio/webm"
                val bitrate = audio.bitrate.takeIf { it > 0 }?.toLong()
                    ?: audio.averageBitrate.takeIf { it > 0 }?.toLong()
                val avgBitrate = audio.averageBitrate.takeIf { it > 0 }?.toLong()
                val contentLength = audio.itagItem?.contentLength?.takeIf { it > 0 }
                val approxDurationMs = audio.itagItem?.approxDurationMs?.takeIf { it > 0 }
                    ?: (streamInfo.duration * 1000L).takeIf { it > 0 }

                PlayerResponse.StreamingData.AdaptiveFormat(
                    itag = audio.itag,
                    mimeType = mimeType,
                    bitrate = bitrate,
                    averageBitrate = avgBitrate,
                    contentLength = contentLength,
                    approxDurationMs = approxDurationMs,
                    url = audio.content,
                )
            }
            .toList()

        if (formats.isEmpty()) return null

        val visionOsUserAgent = YoutubeParsingHelper.getVisionOsUserAgent(
            NewPipe.getPreferredLocalization()
        )

        return PlayerResponse(
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK"),
            playerConfig = null,
            streamingData = PlayerResponse.StreamingData(
                expiresInSeconds = null,
                adaptiveFormats = formats,
            ),
            videoDetails = PlayerResponse.VideoDetails(
                videoId = streamInfo.id.ifBlank { videoId }
            ),
            resolvedUserAgent = visionOsUserAgent,
            resolvedClientName = "NEWPIPE",
        )
    }

    private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val method = request.httpMethod()
            val dataToSend = request.dataToSend()
            val body = when {
                dataToSend != null -> dataToSend.toRequestBody(null)
                method == "POST" || method == "PUT" || method == "PATCH" ->
                    ByteArray(0).toRequestBody(null)
                else -> null
            }

            val okHeaders = Headers.Builder().apply {
                var hasUserAgent = false
                for ((name, values) in request.headers()) {
                    if (name.equals("User-Agent", ignoreCase = true)) {
                        hasUserAgent = true
                    }
                    for (value in values) {
                        add(name, value)
                    }
                }
                if (!hasUserAgent) {
                    Context.DefaultWeb.client.userAgent?.let { add("User-Agent", it) }
                }
            }.build()

            val okRequest = okhttp3.Request.Builder()
                .url(request.url())
                .headers(okHeaders)
                .method(method, body)
                .build()

            return client.newCall(okRequest).execute().use { okResponse ->
                if (okResponse.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                }
                Response(
                    okResponse.code,
                    okResponse.message,
                    okResponse.headers.toMultimap(),
                    okResponse.body?.string() ?: "",
                    okResponse.request.url.toString(),
                )
            }
        }
    }
}
