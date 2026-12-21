@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.pardeepshyoran.vimusic.service

import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import com.pardeepshyoran.vimusic.BuildConfig
import com.pardeepshyoran.vimusic.extractor.NewPipeDownloader
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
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
    if (parsed.rawUserInfo != null || !parsed.userInfo.isNullOrEmpty()) {
        throw IOException("Streaming URL must not contain userinfo")
    }
    val host = parsed.host?.lowercase(Locale.ROOT)?.trimEnd('.')
    if (!isAllowedYoutubeStreamingHost(host)) {
        throw IOException("Disallowed streaming host: $host")
    }
    return parsed.toASCIIString()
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
internal const val MAX_PLAYBACK_REDIRECTS = 5

internal class YoutubeRedirectValidationInterceptor(
    private val maxRedirects: Int = MAX_PLAYBACK_REDIRECTS,
    private val urlValidator: (String) -> String = ::validateYoutubeStreamingUrl,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val initialTargetUrl = urlValidator(request.url.toString()).toHttpUrlOrNull()
            ?: throw IOException("Malformed request URL")
        if (initialTargetUrl != request.url) {
            request = request.newBuilder().url(initialTargetUrl).build()
        }
        var response = chain.proceed(request)
        var redirects = 0
        while (response.isRedirect) {
            if (redirects >= maxRedirects) {
                response.close()
                throw IOException("Too many redirects ($maxRedirects)")
            }
            val location = response.header("Location") ?: return response
            val resolvedUrl = request.url.resolve(location)?.toString() ?: run {
                response.close()
                throw IOException("Invalid redirect Location")
            }
            val validatedUrl = try {
                urlValidator(resolvedUrl)
            } catch (error: IOException) {
                response.close()
                throw error
            }
            val targetUrl = validatedUrl.toHttpUrlOrNull() ?: run {
                response.close()
                throw IOException("Malformed redirect URL")
            }
            val nextRequestBuilder = request.newBuilder().url(targetUrl)
            val redirectMethod = redirectMethodForStatus(request.method, response.code)
            if (redirectMethod != request.method) {
                nextRequestBuilder.method(redirectMethod, null)
                nextRequestBuilder.removeHeader("Transfer-Encoding")
                nextRequestBuilder.removeHeader("Content-Length")
                nextRequestBuilder.removeHeader("Content-Type")
            }
            if (!request.url.host.equals(targetUrl.host, ignoreCase = true) ||
                request.url.port != targetUrl.port
            ) {
                nextRequestBuilder.removeHeader("Authorization")
                nextRequestBuilder.removeHeader("Cookie")
            }
            if (!isAllowedYoutubeStreamingHost(targetUrl.host)) {
                nextRequestBuilder.removeHeader("Origin")
                nextRequestBuilder.removeHeader("Referer")
            }
            response.close()
            request = nextRequestBuilder.build()
            response = chain.proceed(request)
            redirects++
        }
        return response
    }

    private fun redirectMethodForStatus(method: String, statusCode: Int): String = when (statusCode) {
        HTTP_TEMP_REDIRECT, HTTP_PERM_REDIRECT -> method
        HTTP_SEE_OTHER -> if (method == "GET" || method == "HEAD") method else "GET"
        else -> if (method == "POST") "GET" else method
    }

    private companion object {
        const val HTTP_SEE_OTHER = 303
        const val HTTP_TEMP_REDIRECT = 307
        const val HTTP_PERM_REDIRECT = 308
    }
}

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
                    val target = if (BuildConfig.DEBUG) {
                        "uri=${youtubeDataSpec.uri}"
                    } else {
                        "host=${youtubeDataSpec.uri.host}"
                    }
                    Log.w(
                        TAG,
                        "YouTube stream request failed status=${response.responseCode} " +
                            "method=${youtubeDataSpec.httpMethodName} $target"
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
