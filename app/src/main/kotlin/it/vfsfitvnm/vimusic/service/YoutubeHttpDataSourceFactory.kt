@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package it.vfsfitvnm.vimusic.service

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import it.vfsfitvnm.vimusic.extractor.NewPipeDownloader
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Validates that a streaming URL uses HTTPS and targets an allowed YouTube or
 * Googlevideo host (no cleartext HTTP, no userinfo, no arbitrary hosts).
 */
internal fun validateYoutubeStreamingUrl(url: String): String {
    val parsed = runCatching { URI(url) }.getOrElse { error ->
        throw IOException("Malformed streaming URL", error)
    }
    if (!parsed.scheme.equals("https", ignoreCase = true)) {
        throw IOException("Streaming URL must use HTTPS (got ${parsed.scheme})")
    }
    if (!parsed.userInfo.isNullOrEmpty()) {
        throw IOException("Streaming URL must not contain userinfo")
    }
    val host = parsed.host?.lowercase(Locale.ROOT)?.trimEnd('.')
    if (!isAllowedYoutubeStreamingHost(host)) {
        throw IOException("Disallowed streaming host: $host")
    }
    return url
}

internal fun isAllowedYoutubeStreamingHost(host: String?): Boolean {
    val normalized = host?.trim()?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (normalized.isEmpty()) return false
    return normalized == "googlevideo.com" ||
        normalized.endsWith(".googlevideo.com") ||
        normalized == "youtube.com" ||
        normalized.endsWith(".youtube.com") ||
        normalized == "youtube-nocookie.com" ||
        normalized.endsWith(".youtube-nocookie.com")
}

internal fun buildYoutubeRequestUrl(
    originalUrl: String,
    rnParameterEnabled: Boolean,
    requestNumberProvider: () -> Long,
): String {
    val validated = validateYoutubeStreamingUrl(originalUrl)
    val path = runCatching { URI(validated).rawPath }.getOrNull()
    val isVideoPlaybackUrl = path?.startsWith("/videoplayback") == true
    if (!isVideoPlaybackUrl || !rnParameterEnabled) return validated
    if ("&rn=" in validated || "?rn=" in validated) return validated
    val separator = if ('?' in validated) "&rn=" else "?rn="
    return "$validated$separator${requestNumberProvider()}"
}

internal fun buildYoutubeRequestHeaders(
    requestUrl: String,
    isVisionOsStream: Boolean,
    isWebStream: Boolean,
    originalHeaders: Map<String, String>,
    visionOsUserAgentProvider: () -> String = { YoutubeParsingHelper.getVisionOsUserAgent(null) },
    defaultUserAgent: String = NewPipeDownloader.USER_AGENT,
): Map<String, String> = buildMap {
    putAll(originalHeaders)

    if (isWebStream) {
        put("Origin", YOUTUBE_BASE_URL)
        put("Referer", YOUTUBE_BASE_URL)
        put("Sec-Fetch-Dest", "empty")
        put("Sec-Fetch-Mode", "cors")
        put("Sec-Fetch-Site", "cross-site")
    }

    put("TE", "trailers")
    put("User-Agent", if (isVisionOsStream) visionOsUserAgentProvider() else defaultUserAgent)
    put("Accept-Encoding", "identity")
}

private const val YOUTUBE_BASE_URL = "https://www.youtube.com"

class YoutubeHttpDataSourceFactory(
    private val rnParameterEnabled: Boolean = true,
    upstreamFactory: HttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(16_000)
        .setReadTimeoutMs(8_000)
        .setAllowCrossProtocolRedirects(false)
) : DataSource.Factory {
    private val requestNumber = AtomicLong()
    private val upstream = upstreamFactory

    override fun createDataSource(): DataSource = Source(upstream.createDataSource())

    private inner class Source(
        private val upstream: DataSource
    ) : DataSource by upstream {
        override fun open(dataSpec: DataSpec): Long {
            val youtubeDataSpec = dataSpec.forYoutube()
            return runCatching {
                upstream.open(youtubeDataSpec)
            }.onFailure { error ->
                val response = error as? InvalidResponseCodeException
                    ?: error.cause as? InvalidResponseCodeException
                if (response != null) {
                    Log.w(
                        TAG,
                        "YouTube stream request failed status=${response.responseCode} " +
                            "method=${youtubeDataSpec.httpMethodName} " +
                            "uri=${youtubeDataSpec.uri}"
                    )
                }
            }.getOrThrow()
        }
    }

    private fun DataSpec.forYoutube(): DataSpec {
        val originalUrl = uri.toString()
        val requestUrl = buildYoutubeRequestUrl(
            originalUrl = originalUrl,
            rnParameterEnabled = rnParameterEnabled,
            requestNumberProvider = requestNumber::getAndIncrement
        )
        val parsedUri = requestUrl.toUri()
        val isVideoPlaybackUrl = parsedUri.path?.startsWith("/videoplayback") == true
        val isVisionOsStream = YoutubeParsingHelper.isVisionOsStreamingUrl(originalUrl)
        val isWebStream = YoutubeParsingHelper.isWebStreamingUrl(requestUrl)

        val builder = buildUpon()
            .setUri(parsedUri)
            .setHttpRequestHeaders(
                buildYoutubeRequestHeaders(
                    requestUrl = requestUrl,
                    isVisionOsStream = isVisionOsStream,
                    isWebStream = isWebStream,
                    originalHeaders = httpRequestHeaders
                )
            )

        if (isVideoPlaybackUrl && isVisionOsStream) {
            builder.setHttpMethod(DataSpec.HTTP_METHOD_POST).setHttpBody(VISION_OS_POST_BODY)
        }

        return builder.build()
    }

    private val DataSpec.httpMethodName: String
        get() = when (httpMethod) {
            DataSpec.HTTP_METHOD_GET -> "GET"
            DataSpec.HTTP_METHOD_POST -> "POST"
            DataSpec.HTTP_METHOD_HEAD -> "HEAD"
            else -> httpMethod.toString()
        }

    companion object {
        private const val TAG = "YoutubeHttpDataSource"
        private val VISION_OS_POST_BODY = byteArrayOf(0x78, 0)
    }
}
